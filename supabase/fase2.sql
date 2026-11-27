-- =============================================================
--  Hundir la flota multijugador · DEVCHALLENGE 3
--  FASE 2: generar el mapa al empezar la partida
--  - Cada jugador recibe SIEMPRE un cuadrante de 8x8 (64 casillas)
--  - 3 o 4 jugadores: mapa 16x16; los cuadrantes que sobran son
--    "mar abierto" (solo islas, sin barcos). Nadie sabe cuáles.
--  - 2 jugadores: mapa 8x16 (arriba / abajo), sin mar abierto
--  - 3 islas por cuadrante (12 en total), de 1x1 o 2x1
--  - Orden de turnos sorteado
--  Ejecutar entero en Supabase -> SQL Editor -> Run (después de fase1.sql)
-- =============================================================

-- 1. Guardamos qué cuadrante (0-3) le ha tocado a cada jugador
--    0 = arriba-izquierda, 1 = arriba-derecha, 2 = abajo-izquierda, 3 = abajo-derecha
alter table public.jugador_zonas
  add column if not exists cuadrante int check (cuadrante between 0 and 3);

-- 2. Las salas nuevas tienen 16 filas; el ancho es 8 (2 jugadores) o 16 (3-4)
alter table public.salas alter column tamano set default 16;
alter table public.salas add column if not exists ancho int not null default 16;

create or replace function public.crear_sala(
  p_nickname    text,
  p_n_jugadores int,
  p_flota       text default 'pirata'
)
returns json
language plpgsql
security definer
set search_path = public
as $$
declare
  v_uid    uuid := auth.uid();
  v_codigo text;
  v_letras text := 'ABCDEFGHJKLMNPQRSTUVWXYZ';
  v_sala   uuid;
begin
  if v_uid is null then
    raise exception 'No hay sesión';
  end if;
  if p_n_jugadores not between 2 and 4 then
    raise exception 'El número de jugadores debe ser 2, 3 o 4';
  end if;

  loop
    v_codigo := '';
    for i in 1..4 loop
      v_codigo := v_codigo || substr(v_letras, 1 + floor(random() * length(v_letras))::int, 1);
    end loop;
    exit when not exists (select 1 from salas where codigo = v_codigo);
  end loop;

  insert into salas (codigo, host, n_jugadores, tamano)
  values (v_codigo, v_uid, p_n_jugadores, 16)          -- mapa fijo 16x16
  returning id into v_sala;

  insert into jugadores (sala_id, uid, nickname, numero, color, flota)
  values (v_sala, v_uid, trim(p_nickname), 1, color_jugador(1), p_flota);

  return json_build_object('sala_id', v_sala, 'codigo', v_codigo, 'numero', 1);
end;
$$;

-- 3. Empezar la partida: solo el anfitrión, con la sala llena y en espera
create or replace function public.empezar_partida(p_sala uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_sala       salas%rowtype;
  v_jugadores  int;
  v_cuadrantes int[];
  v_jug        record;
  v_i          int := 0;
  v_q          int;
  v_qx         int;
  v_qy         int;
  v_puestas    int;
  v_intentos   int;
  v_x          int;
  v_y          int;
  v_horizontal boolean;
  v_largo      int;
begin
  select * into v_sala from salas where id = p_sala for update;   -- evita doble pulsación

  if not found then
    raise exception 'La sala no existe';
  end if;
  if v_sala.host <> auth.uid() then
    raise exception 'Solo el anfitrión puede empezar la partida';
  end if;
  if v_sala.estado <> 'espera' then
    raise exception 'La partida ya ha empezado';
  end if;

  select count(*) into v_jugadores from jugadores where sala_id = p_sala;
  if v_jugadores <> v_sala.n_jugadores then
    raise exception 'La sala todavía no está llena';
  end if;

  -- 3a. Sortear cuadrantes de 8x8 (64 casillas por jugador, siempre)
  --     2 jugadores: mapa de 8x16 -> cuadrantes 0 (arriba) y 2 (abajo), sin mar abierto
  --     3-4 jugadores: mapa de 16x16 -> 4 cuadrantes; los que sobran son mar abierto
  if v_sala.n_jugadores = 2 then
    select array_agg(q order by random()) into v_cuadrantes from unnest(array[0, 2]) as q;
  else
    select array_agg(q order by random()) into v_cuadrantes from generate_series(0, 3) as q;
  end if;

  delete from jugador_zonas
  where jugador_id in (select id from jugadores where sala_id = p_sala);

  for v_jug in select id from jugadores where sala_id = p_sala order by random() loop
    v_i := v_i + 1;
    v_q := v_cuadrantes[v_i];
    insert into jugador_zonas (jugador_id, cuadrante, x0, y0, x1, y1)
    values (v_jug.id, v_q,
            (v_q % 2) * 8,     (v_q / 2) * 8,
            (v_q % 2) * 8 + 7, (v_q / 2) * 8 + 7);
  end loop;

  -- 3b. Sortear el orden de turnos (1, 2, 3...)
  update jugadores j
  set orden_turno = o.orden
  from (
    select id, row_number() over (order by random()) as orden
    from jugadores where sala_id = p_sala
  ) o
  where j.id = o.id;

  -- 3c. Islas: 3 por cuadrante (también en el mar abierto), de 1x1 o 2x1,
  --     sin solaparse ni tocarse entre sí (dejan hueco para los barcos)
  delete from islas where sala_id = p_sala;

  for v_q in select unnest(case when v_sala.n_jugadores = 2 then array[0, 2] else array[0, 1, 2, 3] end) loop
    v_qx := (v_q % 2) * 8;
    v_qy := (v_q / 2) * 8;
    v_puestas := 0;
    v_intentos := 0;

    while v_puestas < 3 and v_intentos < 200 loop
      v_intentos   := v_intentos + 1;
      v_largo      := case when random() < 0.5 then 1 else 2 end;
      v_horizontal := random() < 0.5;
      v_x := v_qx + floor(random() * (8 - case when v_horizontal then v_largo - 1 else 0 end))::int;
      v_y := v_qy + floor(random() * (8 - case when v_horizontal then 0 else v_largo - 1 end))::int;

      -- ¿Hay otra isla en la casilla o en las 8 de alrededor?
      if not exists (
        select 1 from islas i
        where i.sala_id = p_sala
          and i.x between v_x - 1 and v_x + (case when v_horizontal then v_largo - 1 else 0 end) + 1
          and i.y between v_y - 1 and v_y + (case when v_horizontal then 0 else v_largo - 1 end) + 1
      ) then
        insert into islas (sala_id, x, y) values (p_sala, v_x, v_y);
        if v_largo = 2 then
          insert into islas (sala_id, x, y)
          values (p_sala,
                  v_x + case when v_horizontal then 1 else 0 end,
                  v_y + case when v_horizontal then 0 else 1 end);
        end if;
        v_puestas := v_puestas + 1;
      end if;
    end loop;
  end loop;

  -- 3d. Pasamos a la fase de colocar barcos (el temporizador de 60 s empieza ya)
  update salas
  set estado = 'colocando',
      tamano = 16,                                              -- filas
      ancho  = case when v_sala.n_jugadores = 2 then 8 else 16 end,  -- columnas
      turno_actual = null,
      turno_inicio = now()
  where id = p_sala;
end;
$$;

revoke execute on function public.empezar_partida(uuid) from public, anon;
grant  execute on function public.empezar_partida(uuid) to authenticated;
