-- =============================================================
--  Hundir la flota multijugador · DEVCHALLENGE 3
--  FASE 3: colocar los barcos
--  - Flota de cada jugador: 4 barcos de 4, 3, 2 y 2 casillas
--  - Solo dentro de tu zona, sin pisar islas y sin solaparse.
--    Los barcos pueden estar pegados de cualquier forma
--  - 3 minutos: si se acaba el tiempo, el servidor coloca al azar
--    la flota de quien no haya terminado
--  - Cuando todos están listos, empieza la partida (estado 'jugando')
--  Ejecutar en Supabase -> SQL Editor -> Run (después de fase2b.sql)
-- =============================================================

-- 1. Columnas nuevas
alter table public.jugadores add column if not exists listo boolean not null default false;
alter table public.barcos    add column if not exists diseno text not null default '2a'
  check (diseno ~ '^[234][ab]$');                       -- qué sprite usar: 4a, 4b, 3a, 3b, 2a, 2b

-- 2. ¿Se puede poner este barco aquí? Devuelve NULL si sí, o el motivo si no.
--    Se usa tanto para validar lo que envía la app como para colocar al azar.
create or replace function private.motivo_no_cabe(
  p_jugador uuid, p_tamano int, p_x int, p_y int, p_horizontal boolean
)
returns text
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_sala     uuid;
  v_zona     public.jugador_zonas%rowtype;
begin
  select sala_id into v_sala from public.jugadores where id = p_jugador;
  select * into v_zona from public.jugador_zonas where jugador_id = p_jugador;
  if v_zona.jugador_id is null then
    return 'No tienes zona asignada';
  end if;

  -- Casillas que ocupa el barco (cel.x, cel.y), calculadas en cada comprobación
  if exists (
    select 1 from generate_series(0, p_tamano - 1) as i
    cross join lateral (select p_x + case when p_horizontal then i else 0 end as x,
                               p_y + case when p_horizontal then 0 else i end as y) cel
    where cel.x not between v_zona.x0 and v_zona.x1
       or cel.y not between v_zona.y0 and v_zona.y1
  ) then
    return 'El barco se sale de tu zona';
  end if;

  if exists (
    select 1 from generate_series(0, p_tamano - 1) as i
    cross join lateral (select p_x + case when p_horizontal then i else 0 end as x,
                               p_y + case when p_horizontal then 0 else i end as y) cel
    join public.islas isl on isl.sala_id = v_sala and isl.x = cel.x and isl.y = cel.y
  ) then
    return 'No se puede poner un barco encima de una isla';
  end if;

  -- Contacto con mis otros barcos (regla decidida el 01/12):
  --   los barcos pueden estar pegados de cualquier forma; solo no pueden solaparse
  if exists (
    select 1
    from generate_series(0, p_tamano - 1) as i
    cross join lateral (select p_x + case when p_horizontal then i else 0 end as x,
                               p_y + case when p_horizontal then 0 else i end as y) cel
    cross join public.barcos b
    cross join lateral generate_series(0, b.tamano - 1) as j
    where b.jugador_id = p_jugador
      and b.x + case when b.horizontal then j else 0 end = cel.x
      and b.y + case when b.horizontal then 0 else j end = cel.y
  ) then
    return 'Ese sitio ya lo ocupa otro barco';
  end if;

  return null;
end;
$$;

-- 3. Coloca al azar la flota completa de un jugador (para cuando se acaban los 3 minutos)
create or replace function private.colocar_al_azar(p_jugador uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_sala      uuid;
  v_zona      public.jugador_zonas%rowtype;
  v_tamano    int;
  v_diseno    text;
  v_x         int;
  v_y         int;
  v_h         boolean;
  v_intentos  int;
  v_intento_flota int := 0;
  v_ok        boolean;
begin
  select sala_id into v_sala from public.jugadores where id = p_jugador;
  select * into v_zona from public.jugador_zonas where jugador_id = p_jugador;

  -- Si una colocación se atasca (muy raro), se vuelve a empezar desde cero
  loop
    v_intento_flota := v_intento_flota + 1;
    delete from public.barcos where jugador_id = p_jugador;
    v_ok := true;

    foreach v_tamano in array array[4, 3, 2, 2] loop
      v_diseno := case
        when v_tamano = 2 and exists (select 1 from public.barcos where jugador_id = p_jugador and tamano = 2) then '2b'
        when v_tamano = 2 then '2a'
        else v_tamano::text || (case when random() < 0.5 then 'a' else 'b' end)
      end;
      v_intentos := 0;
      loop
        v_intentos := v_intentos + 1;
        v_h := random() < 0.5;
        v_x := v_zona.x0 + floor(random() * (v_zona.x1 - v_zona.x0 + 1))::int;
        v_y := v_zona.y0 + floor(random() * (v_zona.y1 - v_zona.y0 + 1))::int;
        exit when private.motivo_no_cabe(p_jugador, v_tamano, v_x, v_y, v_h) is null;
        if v_intentos > 300 then
          v_ok := false;
          exit;
        end if;
      end loop;
      exit when not v_ok;
      insert into public.barcos (sala_id, jugador_id, tamano, x, y, horizontal, diseno)
      values (v_sala, p_jugador, v_tamano, v_x, v_y, v_h, v_diseno);
    end loop;

    exit when v_ok;
    if v_intento_flota > 20 then
      raise exception 'No se ha podido colocar la flota al azar';
    end if;
  end loop;

  update public.jugadores set listo = true where id = p_jugador;
end;
$$;

-- 4. Si todos los jugadores vivos están listos, empieza la partida
create or replace function private.comprobar_inicio(p_sala uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  if exists (select 1 from public.salas where id = p_sala and estado = 'colocando')
     and not exists (select 1 from public.jugadores
                     where sala_id = p_sala and not eliminado and not listo) then
    update public.salas
    set estado = 'jugando',
        -- turno_actual guarda el NÚMERO (1-4) del jugador al que le toca
        turno_actual = (select numero from public.jugadores
                        where sala_id = p_sala and not eliminado
                        order by orden_turno limit 1),
        turno_inicio = now()
    where id = p_sala;
  end if;
end;
$$;

-- 5. La app envía la flota colocada: [{"tamano":4,"x":0,"y":0,"horizontal":true,"diseno":"4a"}, ...]
create or replace function public.colocar_flota(p_sala uuid, p_barcos jsonb)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_jugador  jugadores%rowtype;
  v_barco    jsonb;
  v_motivo   text;
  v_tamanos  int[];
begin
  if not exists (select 1 from salas where id = p_sala and estado = 'colocando') then
    raise exception 'Ahora no se pueden colocar barcos';
  end if;

  select * into v_jugador from jugadores where sala_id = p_sala and uid = auth.uid();
  if v_jugador.id is null or v_jugador.eliminado then
    raise exception 'No estás jugando en esta sala';
  end if;
  if v_jugador.listo then
    raise exception 'Tu flota ya está colocada';
  end if;

  select array_agg((b->>'tamano')::int order by (b->>'tamano')::int)
  into v_tamanos from jsonb_array_elements(p_barcos) b;
  if v_tamanos is distinct from array[2, 2, 3, 4] then
    raise exception 'La flota tiene que ser de 4 barcos: 4, 3, 2 y 2 casillas';
  end if;

  delete from barcos where jugador_id = v_jugador.id;

  -- Se insertan uno a uno: cada barco se comprueba contra los anteriores
  for v_barco in select * from jsonb_array_elements(p_barcos) loop
    if left(v_barco->>'diseno', 1) <> v_barco->>'tamano' then
      raise exception 'Diseño de barco no válido';
    end if;
    v_motivo := private.motivo_no_cabe(
      v_jugador.id, (v_barco->>'tamano')::int, (v_barco->>'x')::int,
      (v_barco->>'y')::int, (v_barco->>'horizontal')::boolean);
    if v_motivo is not null then
      raise exception '%', v_motivo;              -- deshace todo lo insertado
    end if;
    insert into barcos (sala_id, jugador_id, tamano, x, y, horizontal, diseno)
    values (p_sala, v_jugador.id, (v_barco->>'tamano')::int, (v_barco->>'x')::int,
            (v_barco->>'y')::int, (v_barco->>'horizontal')::boolean, v_barco->>'diseno');
  end loop;

  update jugadores set listo = true where id = v_jugador.id;
  perform private.comprobar_inicio(p_sala);
end;
$$;

-- 6. Se acabó el tiempo: cualquiera de la sala puede llamarla.
--    Solo actúa si de verdad han pasado 3 minutos (lo comprueba el reloj del servidor).
create or replace function public.cerrar_colocacion(p_sala uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_jug record;
begin
  if not private.es_jugador(p_sala) then
    raise exception 'No estás en esta sala';
  end if;

  perform 1 from salas
  where id = p_sala and estado = 'colocando'
    and turno_inicio < now() - interval '180 seconds'
  for update;
  if not found then
    return;                                        -- todavía queda tiempo, o ya se cerró
  end if;

  for v_jug in select id from jugadores
               where sala_id = p_sala and not eliminado and not listo loop
    perform private.colocar_al_azar(v_jug.id);
  end loop;

  perform private.comprobar_inicio(p_sala);
end;
$$;

-- 7. salir_sala: igual que en fase2b, pero si alguien abandona mientras los
--    demás ya están listos, la partida empieza sin esperarle
create or replace function public.salir_sala(p_sala uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_sala      salas%rowtype;
  v_yo        uuid;
  v_siguiente uuid;
  v_vivos     int;
begin
  select * into v_sala from salas where id = p_sala for update;
  if not found then
    return;
  end if;

  select id into v_yo from jugadores where sala_id = p_sala and uid = auth.uid();
  if v_yo is null then
    return;
  end if;

  if v_sala.estado = 'espera' then
    delete from jugadores where id = v_yo;
    select uid into v_siguiente from jugadores where sala_id = p_sala order by numero limit 1;
    if v_siguiente is null then
      delete from salas where id = p_sala;
    elsif v_sala.host = auth.uid() then
      update salas set host = v_siguiente where id = p_sala;
    end if;
    return;
  end if;

  if v_sala.estado = 'terminada' then
    return;
  end if;

  update jugadores set eliminado = true where id = v_yo;
  update barcos    set hundido   = true where jugador_id = v_yo;

  select count(*) into v_vivos from jugadores where sala_id = p_sala and not eliminado;

  if v_vivos <= 1 then
    update salas
    set estado  = 'terminada',
        ganador = (select uid from jugadores where sala_id = p_sala and not eliminado limit 1)
    where id = p_sala;
    return;
  end if;

  if v_sala.host = auth.uid() then
    update salas
    set host = (select uid from jugadores where sala_id = p_sala and not eliminado order by numero limit 1)
    where id = p_sala;
  end if;

  perform private.comprobar_inicio(p_sala);
end;
$$;

-- 8. Permisos
revoke execute on function private.motivo_no_cabe(uuid, int, int, int, boolean) from public, anon, authenticated;
revoke execute on function private.colocar_al_azar(uuid) from public, anon, authenticated;
revoke execute on function private.comprobar_inicio(uuid) from public, anon, authenticated;

revoke execute on function public.colocar_flota(uuid, jsonb)   from public, anon;
revoke execute on function public.cerrar_colocacion(uuid)     from public, anon;
revoke execute on function public.salir_sala(uuid)            from public, anon;
grant  execute on function public.colocar_flota(uuid, jsonb)   to authenticated;
grant  execute on function public.cerrar_colocacion(uuid)     to authenticated;
grant  execute on function public.salir_sala(uuid)            to authenticated;
