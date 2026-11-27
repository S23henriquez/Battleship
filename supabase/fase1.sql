-- =============================================================
--  Hundir la flota multijugador · DEVCHALLENGE 3
--  FASE 1: tablas, seguridad (RLS) y funciones de sala
--  Ejecutar entero en Supabase -> SQL Editor -> Run
-- =============================================================

-- -------------------------------------------------------------
-- 1. TABLAS
-- -------------------------------------------------------------

create table public.salas (
  id            uuid primary key default gen_random_uuid(),
  codigo        text not null unique,                 -- 4 letras, ej. "KXQT"
  host          uuid not null,                        -- auth.uid() del creador
  n_jugadores   int  not null check (n_jugadores between 2 and 4),
  estado        text not null default 'espera'
                check (estado in ('espera', 'colocando', 'jugando', 'terminada')),
  tamano        int  not null,                        -- 12, 14 o 16 casillas por lado
  turno_actual  int,                                  -- número de jugador al que le toca
  turno_inicio  timestamptz,
  ganador       uuid,
  creada        timestamptz not null default now()
);

create table public.jugadores (
  id           uuid primary key default gen_random_uuid(),
  sala_id      uuid not null references public.salas(id) on delete cascade,
  uid          uuid not null,                         -- auth.uid() del jugador
  nickname     text not null check (char_length(nickname) between 1 and 16),
  numero       int  not null check (numero between 1 and 4),
  color        text not null,
  flota        text not null default 'pirata'
               check (flota in ('pirata', 'vikinga', 'juguetes', 'futurista')),
  orden_turno  int,
  eliminado    boolean not null default false,
  unique (sala_id, uid),
  unique (sala_id, numero)
);

-- La zona va en una tabla aparte para poder ocultarla:
-- cada jugador solo puede leer SU zona.
create table public.jugador_zonas (
  jugador_id  uuid primary key references public.jugadores(id) on delete cascade,
  x0 int not null, y0 int not null,
  x1 int not null, y1 int not null
);

create table public.islas (
  sala_id  uuid not null references public.salas(id) on delete cascade,
  x int not null,
  y int not null,
  primary key (sala_id, x, y)
);

create table public.barcos (
  id          uuid primary key default gen_random_uuid(),
  sala_id     uuid not null references public.salas(id) on delete cascade,
  jugador_id  uuid not null references public.jugadores(id) on delete cascade,
  tamano      int  not null check (tamano between 2 and 4),
  x           int  not null,
  y           int  not null,
  horizontal  boolean not null default true,
  hundido     boolean not null default false
);

create table public.disparos (
  id          uuid primary key default gen_random_uuid(),
  sala_id     uuid not null references public.salas(id) on delete cascade,
  jugador_id  uuid not null references public.jugadores(id) on delete cascade,
  x int not null,
  y int not null,
  resultado   text not null check (resultado in ('agua', 'tocado', 'hundido')),
  creado      timestamptz not null default now(),
  unique (sala_id, x, y)                              -- no se puede repetir casilla
);

-- -------------------------------------------------------------
-- 2. FUNCIÓN AUXILIAR: ¿el usuario actual juega en esta sala?
--    security definer para que la política de "jugadores" no se
--    llame a sí misma en bucle (recursión de RLS).
-- -------------------------------------------------------------

create schema if not exists private;          -- esquema NO expuesto en la API
grant usage on schema private to authenticated;

create or replace function private.es_jugador(p_sala uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.jugadores
    where sala_id = p_sala and uid = (select auth.uid())
  );
$$;

revoke execute on function private.es_jugador(uuid) from public, anon;
grant  execute on function private.es_jugador(uuid) to authenticated;

-- Índices en las columnas que usan las políticas y las claves foráneas
create index jugadores_uid_idx      on public.jugadores (uid);
create index jugadores_sala_idx     on public.jugadores (sala_id);
create index barcos_sala_idx        on public.barcos (sala_id);
create index barcos_jugador_idx     on public.barcos (jugador_id);
create index disparos_jugador_idx   on public.disparos (jugador_id);

-- -------------------------------------------------------------
-- 3. SEGURIDAD (RLS)
--    OJO: los usuarios anónimos tienen el rol "authenticated".
--    Por eso NINGUNA política es "using (true)": todas comprueban
--    auth.uid(). Solo hay políticas de LECTURA; todas las escrituras
--    pasan por funciones RPC que validan las reglas.
-- -------------------------------------------------------------

alter table public.salas          enable row level security;
alter table public.jugadores      enable row level security;
alter table public.jugador_zonas  enable row level security;
alter table public.islas          enable row level security;
alter table public.barcos         enable row level security;
alter table public.disparos       enable row level security;

create policy "salas: solo sus jugadores"
  on public.salas for select to authenticated
  using (private.es_jugador(id));

create policy "jugadores: solo los de la misma sala"
  on public.jugadores for select to authenticated
  using (private.es_jugador(sala_id));

create policy "zonas: solo la propia"
  on public.jugador_zonas for select to authenticated
  using (exists (
    select 1 from public.jugadores j
    where j.id = jugador_id and j.uid = (select auth.uid())
  ));

create policy "islas: solo los de la sala"
  on public.islas for select to authenticated
  using (private.es_jugador(sala_id));

create policy "barcos: los propios, o los hundidos de tu sala"
  on public.barcos for select to authenticated
  using (
    exists (select 1 from public.jugadores j
            where j.id = jugador_id and j.uid = (select auth.uid()))
    or (hundido and private.es_jugador(sala_id))
  );

create policy "disparos: solo los de la sala"
  on public.disparos for select to authenticated
  using (private.es_jugador(sala_id));

-- La app (rol authenticated) necesita permiso para LEER las tablas por la API.
-- Sin esto: "permission denied". El RLS sigue filtrando qué filas ve cada uno.
grant usage on schema public to authenticated;
grant select on public.salas, public.jugadores, public.jugador_zonas,
                public.islas, public.barcos, public.disparos to authenticated;

-- El rol "anon" (sin sesión) no necesita tocar nada.
revoke all on public.salas, public.jugadores, public.jugador_zonas,
              public.islas, public.barcos, public.disparos from anon;

-- -------------------------------------------------------------
-- 4. FUNCIONES RPC (los "endpoints" de la fase 1)
--    security definer: se ejecutan con permisos del dueño de la BD
--    para poder escribir aunque el cliente solo tenga permiso de
--    lectura. Por eso validan TODO dentro.
-- -------------------------------------------------------------

-- Color fijo por número de jugador (el icono lo pone la app)
create or replace function public.color_jugador(p_numero int)
returns text
language sql
immutable
as $$
  select case p_numero
    when 1 then '#E63946'   -- rojo     · ancla
    when 2 then '#F4A261'   -- naranja  · estrella
    when 3 then '#2A9D8F'   -- verde    · triángulo
    else        '#7B2CBF'   -- morado   · rombo
  end;
$$;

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
  v_letras text := 'ABCDEFGHJKLMNPQRSTUVWXYZ';   -- sin I ni O (se confunden)
  v_sala   uuid;
begin
  if v_uid is null then
    raise exception 'No hay sesión';
  end if;
  if p_n_jugadores not between 2 and 4 then
    raise exception 'El número de jugadores debe ser 2, 3 o 4';
  end if;

  -- Código de 4 letras que no esté en uso
  loop
    v_codigo := '';
    for i in 1..4 loop
      v_codigo := v_codigo || substr(v_letras, 1 + floor(random() * length(v_letras))::int, 1);
    end loop;
    exit when not exists (select 1 from salas where codigo = v_codigo);
  end loop;

  insert into salas (codigo, host, n_jugadores, tamano)
  values (v_codigo, v_uid, p_n_jugadores,
          case p_n_jugadores when 2 then 12 when 3 then 14 else 16 end)
  returning id into v_sala;

  insert into jugadores (sala_id, uid, nickname, numero, color, flota)
  values (v_sala, v_uid, trim(p_nickname), 1, color_jugador(1), p_flota);

  return json_build_object('sala_id', v_sala, 'codigo', v_codigo, 'numero', 1);
end;
$$;

create or replace function public.unirse_sala(
  p_codigo   text,
  p_nickname text,
  p_flota    text default 'pirata'
)
returns json
language plpgsql
security definer
set search_path = public
as $$
declare
  v_uid     uuid := auth.uid();
  v_sala    salas%rowtype;
  v_numero  int;
  v_ocupados int;
begin
  if v_uid is null then
    raise exception 'No hay sesión';
  end if;

  select * into v_sala from salas
  where codigo = upper(trim(p_codigo))
  for update;                                   -- bloquea la fila: evita que dos se unan a la vez al último hueco

  if not found then
    raise exception 'No existe ninguna sala con ese código';
  end if;

  -- Reconexión: si ya estaba dentro, devolvemos su sitio
  select numero into v_numero from jugadores
  where sala_id = v_sala.id and uid = v_uid;
  if found then
    return json_build_object('sala_id', v_sala.id, 'codigo', v_sala.codigo, 'numero', v_numero);
  end if;

  if v_sala.estado <> 'espera' then
    raise exception 'La partida ya ha empezado';
  end if;

  select count(*) into v_ocupados from jugadores where sala_id = v_sala.id;
  if v_ocupados >= v_sala.n_jugadores then
    raise exception 'La sala está llena';
  end if;

  -- Primer número libre
  select min(n) into v_numero
  from generate_series(1, v_sala.n_jugadores) as n
  where n not in (select numero from jugadores where sala_id = v_sala.id);

  insert into jugadores (sala_id, uid, nickname, numero, color, flota)
  values (v_sala.id, v_uid, trim(p_nickname), v_numero, color_jugador(v_numero), p_flota);

  return json_build_object('sala_id', v_sala.id, 'codigo', v_sala.codigo, 'numero', v_numero);
end;
$$;

create or replace function public.cambiar_flota(p_sala uuid, p_flota text)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  update jugadores j
  set flota = p_flota
  from salas s
  where j.sala_id = p_sala
    and j.uid = (select auth.uid())
    and s.id = j.sala_id
    and s.estado = 'espera';                    -- solo se cambia en la sala de espera
end;
$$;

create or replace function public.salir_sala(p_sala uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_siguiente uuid;
begin
  delete from jugadores
  where sala_id = p_sala and uid = auth.uid()
    and exists (select 1 from salas where id = p_sala and estado = 'espera');

  -- Si se va el host, el siguiente jugador pasa a ser host; si no queda nadie, se borra la sala
  select uid into v_siguiente from jugadores where sala_id = p_sala order by numero limit 1;
  if v_siguiente is null then
    delete from salas where id = p_sala and estado = 'espera';
  else
    update salas set host = v_siguiente
    where id = p_sala and host = auth.uid();
  end if;
end;
$$;

-- Solo usuarios con sesión (anónima o no) pueden llamar a las funciones
revoke execute on function public.crear_sala(text, int, text)  from public, anon;
revoke execute on function public.unirse_sala(text, text, text) from public, anon;
revoke execute on function public.cambiar_flota(uuid, text)     from public, anon;
revoke execute on function public.salir_sala(uuid)              from public, anon;
grant  execute on function public.crear_sala(text, int, text)  to authenticated;
grant  execute on function public.unirse_sala(text, text, text) to authenticated;
grant  execute on function public.cambiar_flota(uuid, text)     to authenticated;
grant  execute on function public.salir_sala(uuid)              to authenticated;

-- -------------------------------------------------------------
-- 5. TIEMPO REAL
--    Realtime respeta las políticas RLS: cada jugador solo recibe
--    los cambios de su sala.
-- -------------------------------------------------------------

alter publication supabase_realtime add table public.salas, public.jugadores;
