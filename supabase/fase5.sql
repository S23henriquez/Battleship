-- =============================================================
--  Hundir la flota multijugador · DEVCHALLENGE 3
--  FASE 5: resultado de la partida y revancha
--  - Nicknames siempre en una sola línea (sin saltos ni tabuladores)
--  - Se guarda cuándo empieza la batalla, cuándo termina y cuándo cae cada jugador
--  - resultado(sala): el "endpoint" que pide el enunciado. Devuelve quién ha ganado,
--    la clasificación y las estadísticas de cada jugador.
--    Por HTTP: POST {SUPABASE_URL}/rest/v1/rpc/resultado  {"p_sala": "<uuid>"}
--  - revancha(sala): crea (o devuelve) una sala nueva para volver a jugar
--  Ejecutar en Supabase -> SQL Editor -> Run (después de fase4.sql)
-- =============================================================

-- -------------------------------------------------------------
-- 1. NICKNAMES DE UNA SOLA LÍNEA
--    En el emulador, la tecla Intro del teclado del ordenador metió un salto de línea
--    en un nombre ("alejandro 2" + Intro + "fun"). El servidor lo limpia siempre,
--    venga de donde venga: espacios, saltos y tabuladores seguidos -> un solo espacio.
-- -------------------------------------------------------------
create or replace function private.limpiar_nickname()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.nickname := left(btrim(regexp_replace(new.nickname, '[[:space:][:cntrl:]]+', ' ', 'g')), 16);
  if new.nickname = '' then
    raise exception 'Escribe un nickname';
  end if;
  return new;
end;
$$;

drop trigger if exists limpiar_nickname on public.jugadores;
create trigger limpiar_nickname
  before insert or update of nickname on public.jugadores
  for each row execute function private.limpiar_nickname();

-- Arreglar los nombres que ya estaban guardados con saltos de línea
update public.jugadores
set nickname = coalesce(nullif(left(btrim(regexp_replace(nickname, '[[:space:][:cntrl:]]+', ' ', 'g')), 16), ''), 'Jugador')
where nickname ~ '[[:cntrl:]]' or nickname <> btrim(nickname);

-- Y una regla en la tabla, por si algún día se cuela por otro camino
alter table public.jugadores drop constraint if exists nickname_una_linea;
alter table public.jugadores add constraint nickname_una_linea check (nickname !~ '[[:cntrl:]]');

-- -------------------------------------------------------------
-- 2. TIEMPOS DE LA PARTIDA (los rellenan triggers: no hay que tocar las funciones de antes)
-- -------------------------------------------------------------
alter table public.salas     add column if not exists batalla_inicio timestamptz;
alter table public.salas     add column if not exists terminada_en   timestamptz;
alter table public.salas     add column if not exists revancha       uuid references public.salas(id) on delete set null;
alter table public.jugadores add column if not exists eliminado_en   timestamptz;

create or replace function private.tiempos_sala()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.estado = 'jugando' and old.estado is distinct from 'jugando' then
    new.batalla_inicio := now();
  end if;
  if new.estado = 'terminada' and old.estado is distinct from 'terminada' then
    new.terminada_en := now();
  end if;
  return new;
end;
$$;

drop trigger if exists tiempos_sala on public.salas;
create trigger tiempos_sala
  before update of estado on public.salas
  for each row execute function private.tiempos_sala();

create or replace function private.tiempo_eliminado()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.eliminado and not old.eliminado then
    new.eliminado_en := now();
  end if;
  return new;
end;
$$;

drop trigger if exists tiempo_eliminado on public.jugadores;
create trigger tiempo_eliminado
  before update of eliminado on public.jugadores
  for each row execute function private.tiempo_eliminado();

-- -------------------------------------------------------------
-- 3. ¿POR QUÉ QUEDÓ FUERA UN JUGADOR?
--    null = sigue jugando · 'hundido' = le hundieron los 4 barcos
--    'sin_disparar' = perdió 3 turnos seguidos · 'abandono' = pulsó Abandonar
-- -------------------------------------------------------------
create or replace function private.motivo_eliminacion(p_jugador uuid)
returns text
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_j public.jugadores%rowtype;
begin
  select * into v_j from public.jugadores where id = p_jugador;
  if v_j.id is null or not v_j.eliminado then
    return null;
  end if;
  if v_j.turnos_saltados >= 3 then
    return 'sin_disparar';
  end if;
  -- Hundido "de verdad": tenía barcos y TODAS sus casillas recibieron un disparo
  if exists (select 1 from public.barcos where jugador_id = v_j.id)
     and not exists (
       select 1
       from public.barcos b
       cross join lateral generate_series(0, b.tamano - 1) as i
       where b.jugador_id = v_j.id
         and not exists (
           select 1 from public.disparos d
           where d.sala_id = v_j.sala_id
             and d.x = b.x + case when b.horizontal then i else 0 end
             and d.y = b.y + case when b.horizontal then 0 else i end))
  then
    return 'hundido';
  end if;
  return 'abandono';
end;
$$;

-- -------------------------------------------------------------
-- 4. RESULTADO: el endpoint que pide el enunciado
--    Cualquier jugador de la sala puede pedirlo (también a mitad de partida:
--    entonces "terminada" es false y no hay ganador todavía).
-- -------------------------------------------------------------
create or replace function public.resultado(p_sala uuid)
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
declare
  v_sala      salas%rowtype;
  v_ganador   jugadores%rowtype;
  v_jugadores jsonb;
  v_revancha  text;
begin
  if not private.es_jugador(p_sala) then
    raise exception 'No estás en esta sala';
  end if;

  select * into v_sala from salas where id = p_sala;
  select * into v_ganador from jugadores where sala_id = p_sala and uid = v_sala.ganador;
  select codigo into v_revancha from salas where id = v_sala.revancha;

  -- Clasificación: el ganador primero; después los que siguen vivos;
  -- después los eliminados, del último en caer al primero.
  select jsonb_agg(fila order by puesto)
  into v_jugadores
  from (
    select
      row_number() over (
        order by case when j.uid = v_sala.ganador then 0 when not j.eliminado then 1 else 2 end,
                 j.eliminado_en desc nulls last,
                 j.orden_turno, j.numero
      ) as puesto,
      j.*
    from jugadores j
    where j.sala_id = p_sala
  ) j
  cross join lateral (
    select
      count(*)                                     as disparos,
      count(*) filter (where d.resultado <> 'agua') as aciertos,
      count(*) filter (where d.resultado = 'hundido') as hundidos
    from disparos d
    where d.jugador_id = j.id
  ) s
  cross join lateral (
    select jsonb_build_object(
      'puesto',         j.puesto,
      'nickname',       j.nickname,
      'numero',         j.numero,
      'color',          j.color,
      'flota',          j.flota,
      'soy_yo',         j.uid = auth.uid(),
      'ganador',        j.uid = v_sala.ganador,
      'eliminado',      j.eliminado,
      'motivo',         private.motivo_eliminacion(j.id),
      'disparos',       s.disparos,
      'aciertos',       s.aciertos,
      'punteria',       case when s.disparos = 0 then 0 else round(100.0 * s.aciertos / s.disparos)::int end,
      'barcos_hundidos', s.hundidos,
      'barcos_a_flote', (select count(*) from barcos b where b.jugador_id = j.id and not b.hundido)
    ) as fila
  ) f;

  return jsonb_build_object(
    'sala',              v_sala.id,
    'codigo',            v_sala.codigo,
    'estado',            v_sala.estado,
    'terminada',         v_sala.estado = 'terminada',
    'ganador',           case when v_ganador.id is null then null
                              else jsonb_build_object('nickname', v_ganador.nickname,
                                                      'numero',   v_ganador.numero,
                                                      'color',    v_ganador.color) end,
    'duracion_segundos', case when v_sala.batalla_inicio is null then null
                              else extract(epoch from coalesce(v_sala.terminada_en, now()) - v_sala.batalla_inicio)::int end,
    'total_disparos',    (select count(*) from disparos where sala_id = p_sala),
    'revancha_codigo',   v_revancha,
    'jugadores',         coalesce(v_jugadores, '[]'::jsonb)
  );
end;
$$;

-- -------------------------------------------------------------
-- 5. REVANCHA ("Otra partida")
--    El primero que la pide crea una sala nueva (y es su anfitrión);
--    los demás reciben el código de esa misma sala para unirse.
--    Plazas = jugadores que no abandonaron (mínimo 2).
-- -------------------------------------------------------------
create or replace function public.revancha(p_sala uuid)
returns json
language plpgsql
security definer
set search_path = public
as $$
declare
  v_sala   salas%rowtype;
  v_yo     jugadores%rowtype;
  v_codigo text;
  v_n      int;
  v_nueva  json;
begin
  -- Bloqueo: si dos piden la revancha a la vez, solo se crea UNA sala
  select * into v_sala from salas where id = p_sala for update;
  if not found or v_sala.estado <> 'terminada' then
    raise exception 'La partida todavía no ha terminado';
  end if;

  select * into v_yo from jugadores where sala_id = p_sala and uid = auth.uid();
  if v_yo.id is null then
    raise exception 'No estás en esta sala';
  end if;

  -- ¿Ya la ha creado otro? Entonces te damos su código
  if v_sala.revancha is not null then
    select codigo into v_codigo from salas where id = v_sala.revancha and estado = 'espera';
    if v_codigo is not null then
      return json_build_object('sala_id', v_sala.revancha, 'codigo', v_codigo, 'creada', false);
    end if;
    -- La sala de revancha ya empezó o desapareció: se crea otra
  end if;

  select greatest(2, count(*)) into v_n
  from jugadores j
  where j.sala_id = p_sala
    and private.motivo_eliminacion(j.id) is distinct from 'abandono';
  v_n := least(v_n, 4);

  v_nueva := public.crear_sala(v_yo.nickname, v_n, v_yo.flota);
  update salas set revancha = (v_nueva->>'sala_id')::uuid where id = p_sala;

  return json_build_object('sala_id', v_nueva->>'sala_id', 'codigo', v_nueva->>'codigo', 'creada', true);
end;
$$;

-- -------------------------------------------------------------
-- 6. PERMISOS
-- -------------------------------------------------------------
revoke execute on function private.motivo_eliminacion(uuid) from public, anon, authenticated;
revoke execute on function private.limpiar_nickname()       from public, anon, authenticated;
revoke execute on function private.tiempos_sala()           from public, anon, authenticated;
revoke execute on function private.tiempo_eliminado()       from public, anon, authenticated;

revoke execute on function public.resultado(uuid) from public, anon;
revoke execute on function public.revancha(uuid)  from public, anon;
grant  execute on function public.resultado(uuid) to authenticated;
grant  execute on function public.revancha(uuid)  to authenticated;

-- Que la API vea las funciones nuevas (evita el error PGRST202)
notify pgrst, 'reload schema';
