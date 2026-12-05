# Base de datos (Supabase)

Scripts SQL del juego, en el orden en que se ejecutaron en el SQL Editor de Supabase.

| Archivo | Qué hace |
|---|---|
| `fase1.sql` | Tablas, seguridad RLS, permisos y funciones de sala (`crear_sala`, `unirse_sala`, `cambiar_flota`, `salir_sala`) |
| `fase2.sql` | Mapa: `empezar_partida` (zonas de 8x8, islas, orden de turnos). Ya incluye los cambios de `fase2c` |
| `fase2b.sql` | `salir_sala` nueva: abandonar una partida empezada = quedar eliminado |
| `fase2c.sql` | Mapa de 8x16 para 2 jugadores (solo hace falta si ya se había ejecutado la primera versión de `fase2.sql`) |
| `fase3.sql` | Colocar barcos: `colocar_flota`, `cerrar_colocacion` (3 min, coloca al azar a quien no haya terminado) |
| `fase4.sql` | Turnos y disparos: `disparar`, `saltar_turno` (20 s; 3 turnos perdidos seguidos = eliminado), `salir_sala` pasa el turno |
| `fase5.sql` | Resultado y revancha: `resultado(sala)` (el endpoint con el ganador y las estadísticas), `revancha(sala)`, nicknames de una sola línea |

**Proyecto nuevo desde cero:** ejecutar `fase1.sql`, `fase2.sql`, `fase2b.sql`, `fase3.sql`, `fase4.sql` y `fase5.sql`, en ese orden.

## El endpoint del resultado

`resultado` es una función de Postgres que Supabase publica como endpoint HTTP:

```
POST {SUPABASE_URL}/rest/v1/rpc/resultado
apikey: {clave publicable}
Authorization: Bearer {token de la sesión del jugador}
Content-Type: application/json

{"p_sala": "<id de la sala>"}
```

Devuelve el ganador, la duración de la batalla y, para cada jugador, su puesto, por qué quedó fuera
(`hundido`, `sin_disparar` o `abandono`), disparos, aciertos, puntería y barcos hundidos.
Solo responde a jugadores de esa sala.
