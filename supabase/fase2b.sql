-- =============================================================
--  Hundir la flota multijugador · DEVCHALLENGE 3
--  FASE 2b: poder abandonar una partida empezada
--  - En la sala de espera: salir = desaparecer de la sala (igual que antes)
--  - Con la partida en marcha: abandonar = quedar ELIMINADO
--    (sus barcos cuentan como hundidos). Si solo queda 1 jugador vivo,
--    la partida termina y ese jugador gana.
--  Ejecutar en Supabase -> SQL Editor -> Run (después de fase2.sql)
-- =============================================================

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
    return;                                     -- no estabas en esta sala
  end if;

  -- 1. Sala de espera: te vas de la sala
  if v_sala.estado = 'espera' then
    delete from jugadores where id = v_yo;

    select uid into v_siguiente from jugadores where sala_id = p_sala order by numero limit 1;
    if v_siguiente is null then
      delete from salas where id = p_sala;     -- no queda nadie
    elsif v_sala.host = auth.uid() then
      update salas set host = v_siguiente where id = p_sala;
    end if;
    return;
  end if;

  -- 2. Partida terminada: no hay nada que hacer
  if v_sala.estado = 'terminada' then
    return;
  end if;

  -- 3. Partida en marcha: abandonar = quedar eliminado
  update jugadores set eliminado = true where id = v_yo;
  update barcos    set hundido   = true where jugador_id = v_yo;

  select count(*) into v_vivos
  from jugadores where sala_id = p_sala and not eliminado;

  if v_vivos <= 1 then
    -- Solo queda uno: gana él
    update salas
    set estado  = 'terminada',
        ganador = (select uid from jugadores where sala_id = p_sala and not eliminado limit 1)
    where id = p_sala;
  elsif v_sala.host = auth.uid() then
    -- El anfitrión se va: pasa a otro jugador que siga vivo
    update salas
    set host = (select uid from jugadores where sala_id = p_sala and not eliminado order by numero limit 1)
    where id = p_sala;
  end if;
end;
$$;

revoke execute on function public.salir_sala(uuid) from public, anon;
grant  execute on function public.salir_sala(uuid) to authenticated;
