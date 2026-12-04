-- =============================================================
--  Hundir la flota multijugador · DEVCHALLENGE 3
--  FASE 4: turnos y disparos
--  - En tu turno disparas a una casilla del mapa: agua, tocado o hundido
--  - No se puede disparar a tu propia zona, a una isla ni a una casilla ya disparada
--  - 1 disparo por turno, aciertes o no
--  - 20 s por turno: si no disparas, pierdes el turno (saltar_turno)
--  - Quien pierde 3 turnos seguidos queda eliminado
--  - Gana el último jugador con barcos a flote
--  Ejecutar en Supabase -> SQL Editor -> Run (después de fase3.sql)
-- =============================================================

-- 1. Columna nueva: turnos seguidos sin disparar
alter table public.jugadores add column if not exists turnos_saltados int not null default 0;

-- Índice para buscar rápido los disparos de una sala
create index if not exists disparos_sala_idx on public.disparos (sala_id);

-- 2. Pasa el turno al siguiente jugador vivo según orden_turno
--    (funciona aunque el jugador actual acabe de quedar eliminado)
create or replace function private.pasar_turno(p_sala uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_orden_actual int;
  v_siguiente    int;
begin
  select j.orden_turno into v_orden_actual
  from public.salas s
  join public.jugadores j on j.sala_id = s.id and j.numero = s.turno_actual
  where s.id = p_sala;

  -- El primero vivo que va después del actual...
  select numero into v_siguiente from public.jugadores
  where sala_id = p_sala and not eliminado and orden_turno > coalesce(v_orden_actual, -1)
  order by orden_turno limit 1;

  -- ...y si no hay, se vuelve a empezar por el principio
  if v_siguiente is null then
    select numero into v_siguiente from public.jugadores
    where sala_id = p_sala and not eliminado
    order by orden_turno limit 1;
  end if;

  update public.salas
  set turno_actual = v_siguiente, turno_inicio = now()
  where id = p_sala;
end;
$$;

-- 3. Elimina a un jugador: todos sus barcos quedan hundidos (y visibles para todos)
create or replace function private.eliminar_jugador(p_jugador uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  update public.jugadores set eliminado = true where id = p_jugador;
  update public.barcos    set hundido   = true where jugador_id = p_jugador;
end;
$$;

-- 4. Si solo queda un jugador vivo, termina la partida. Devuelve true si ha terminado.
create or replace function private.comprobar_ganador(p_sala uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_vivos int;
begin
  select count(*) into v_vivos from public.jugadores where sala_id = p_sala and not eliminado;
  if v_vivos <= 1 then
    update public.salas
    set estado = 'terminada',
        turno_actual = null,
        ganador = (select uid from public.jugadores
                   where sala_id = p_sala and not eliminado limit 1)
    where id = p_sala;
    return true;
  end if;
  return false;
end;
$$;

-- 5. DISPARAR. Devuelve lo que ha pasado, para que la app muestre el aviso:
--    {"resultado":"hundido","tamano":3,"dueno":"Roc","eliminado":"Roc","terminada":false}
create or replace function public.disparar(p_sala uuid, p_x int, p_y int)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_sala       salas%rowtype;
  v_yo         jugadores%rowtype;
  v_zona       jugador_zonas%rowtype;
  v_barco      barcos%rowtype;
  v_resultado  text;
  v_tocadas    int;
  v_dueno      jugadores%rowtype;
  v_eliminado  text;
  v_terminada  boolean := false;
begin
  -- Se bloquea la sala: si a la vez llega otro disparo o un saltar_turno,
  -- espera a que este termine y así nunca se pisan
  select * into v_sala from salas where id = p_sala for update;
  if not found or v_sala.estado <> 'jugando' then
    raise exception 'La partida no está en juego';
  end if;

  select * into v_yo from jugadores where sala_id = p_sala and uid = auth.uid();
  if v_yo.id is null or v_yo.eliminado then
    raise exception 'No estás jugando en esta sala';
  end if;
  if v_sala.turno_actual is distinct from v_yo.numero then
    raise exception 'No es tu turno';
  end if;

  if p_x not between 0 and v_sala.ancho - 1 or p_y not between 0 and v_sala.tamano - 1 then
    raise exception 'Esa casilla está fuera del mapa';
  end if;

  select * into v_zona from jugador_zonas where jugador_id = v_yo.id;
  if p_x between v_zona.x0 and v_zona.x1 and p_y between v_zona.y0 and v_zona.y1 then
    raise exception 'No puedes disparar a tu propia zona';
  end if;

  if exists (select 1 from islas where sala_id = p_sala and x = p_x and y = p_y) then
    raise exception 'No se puede disparar a una isla';
  end if;

  if exists (select 1 from disparos where sala_id = p_sala and x = p_x and y = p_y) then
    raise exception 'Ya se ha disparado a esa casilla';
  end if;

  -- ¿Hay un barco en esa casilla?
  select b.* into v_barco
  from barcos b
  cross join lateral generate_series(0, b.tamano - 1) as i
  where b.sala_id = p_sala
    and b.x + case when b.horizontal then i else 0 end = p_x
    and b.y + case when b.horizontal then 0 else i end = p_y
  limit 1;

  -- Los barcos de quien abandona quedan hundidos y a la vista: no tiene sentido dispararles
  if v_barco.hundido then
    raise exception 'Ahí ya hay un barco hundido';
  end if;

  if v_barco.id is null then
    v_resultado := 'agua';
  else
    -- Casillas de ese barco que ya estaban tocadas (sin contar este disparo)
    select count(*) into v_tocadas
    from generate_series(0, v_barco.tamano - 1) as i
    join disparos d on d.sala_id = p_sala
      and d.x = v_barco.x + case when v_barco.horizontal then i else 0 end
      and d.y = v_barco.y + case when v_barco.horizontal then 0 else i end;

    if v_tocadas + 1 >= v_barco.tamano then
      v_resultado := 'hundido';
      update barcos set hundido = true where id = v_barco.id;
    else
      v_resultado := 'tocado';
    end if;
  end if;

  insert into disparos (sala_id, jugador_id, x, y, resultado)
  values (p_sala, v_yo.id, p_x, p_y, v_resultado);

  update jugadores set turnos_saltados = 0 where id = v_yo.id;

  if v_resultado = 'hundido' then
    select * into v_dueno from jugadores where id = v_barco.jugador_id;
    -- ¿Le quedan barcos a flote al dueño?
    if not exists (select 1 from barcos where jugador_id = v_dueno.id and not hundido) then
      perform private.eliminar_jugador(v_dueno.id);
      v_eliminado := v_dueno.nickname;
      v_terminada := private.comprobar_ganador(p_sala);
    end if;
  end if;

  if not v_terminada then
    perform private.pasar_turno(p_sala);
  end if;

  return jsonb_build_object(
    'resultado', v_resultado,
    'tamano',    case when v_resultado = 'hundido' then v_barco.tamano end,
    'dueno',     case when v_resultado = 'hundido' then v_dueno.nickname end,
    'eliminado', v_eliminado,
    'terminada', v_terminada
  );
end;
$$;

-- 6. SALTAR TURNO: cualquiera de la sala puede llamarla cuando su cuenta atrás llega a 0.
--    Solo actúa si de verdad han pasado 20 s (lo comprueba el reloj del servidor).
create or replace function public.saltar_turno(p_sala uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_sala    salas%rowtype;
  v_actual  jugadores%rowtype;
begin
  if not private.es_jugador(p_sala) then
    raise exception 'No estás en esta sala';
  end if;

  select * into v_sala from salas
  where id = p_sala and estado = 'jugando'
    and turno_inicio < now() - interval '20 seconds'
  for update;
  if not found then
    return;                         -- todavía queda tiempo, o alguien ya lo ha saltado
  end if;

  select * into v_actual from jugadores where sala_id = p_sala and numero = v_sala.turno_actual;

  update jugadores set turnos_saltados = turnos_saltados + 1 where id = v_actual.id;

  -- 3 turnos seguidos sin disparar: eliminado
  if v_actual.turnos_saltados + 1 >= 3 then
    perform private.eliminar_jugador(v_actual.id);
    if private.comprobar_ganador(p_sala) then
      return;
    end if;
  end if;

  perform private.pasar_turno(p_sala);
end;
$$;

-- 7. salir_sala: igual que en fase3, pero ahora usa las funciones comunes
--    y, si abandona el jugador al que le tocaba, el turno pasa al siguiente
create or replace function public.salir_sala(p_sala uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_sala      salas%rowtype;
  v_yo        jugadores%rowtype;
  v_siguiente uuid;
begin
  select * into v_sala from salas where id = p_sala for update;
  if not found then
    return;
  end if;

  select * into v_yo from jugadores where sala_id = p_sala and uid = auth.uid();
  if v_yo.id is null then
    return;
  end if;

  if v_sala.estado = 'espera' then
    delete from jugadores where id = v_yo.id;
    select uid into v_siguiente from jugadores where sala_id = p_sala order by numero limit 1;
    if v_siguiente is null then
      delete from salas where id = p_sala;
    elsif v_sala.host = auth.uid() then
      update salas set host = v_siguiente where id = p_sala;
    end if;
    return;
  end if;

  if v_sala.estado = 'terminada' or v_yo.eliminado then
    return;
  end if;

  perform private.eliminar_jugador(v_yo.id);

  if private.comprobar_ganador(p_sala) then
    return;
  end if;

  if v_sala.host = auth.uid() then
    update salas
    set host = (select uid from jugadores where sala_id = p_sala and not eliminado order by numero limit 1)
    where id = p_sala;
  end if;

  if v_sala.estado = 'colocando' then
    perform private.comprobar_inicio(p_sala);
  elsif v_sala.estado = 'jugando' and v_sala.turno_actual = v_yo.numero then
    perform private.pasar_turno(p_sala);
  end if;
end;
$$;

-- 8. Tiempo real: avisar también de cada disparo nuevo
do $$
begin
  if not exists (select 1 from pg_publication_tables
                 where pubname = 'supabase_realtime' and schemaname = 'public'
                   and tablename = 'disparos') then
    alter publication supabase_realtime add table public.disparos;
  end if;
end;
$$;

-- 9. Permisos
revoke execute on function private.pasar_turno(uuid)       from public, anon, authenticated;
revoke execute on function private.eliminar_jugador(uuid)  from public, anon, authenticated;
revoke execute on function private.comprobar_ganador(uuid) from public, anon, authenticated;

revoke execute on function public.disparar(uuid, int, int) from public, anon;
revoke execute on function public.saltar_turno(uuid)       from public, anon;
revoke execute on function public.salir_sala(uuid)         from public, anon;
grant  execute on function public.disparar(uuid, int, int) to authenticated;
grant  execute on function public.saltar_turno(uuid)       to authenticated;
grant  execute on function public.salir_sala(uuid)         to authenticated;

-- 10. Que la API vea las funciones nuevas (evita el error PGRST202)
notify pgrst, 'reload schema';
