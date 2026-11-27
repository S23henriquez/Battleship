# Base de datos (Supabase)

Scripts SQL del juego, en el orden en que se ejecutaron en el SQL Editor de Supabase.

| Archivo | Qué hace |
|---|---|
| `fase1.sql` | Tablas, seguridad RLS, permisos y funciones de sala (`crear_sala`, `unirse_sala`, `cambiar_flota`, `salir_sala`) |
| `fase2.sql` | Mapa: `empezar_partida` (zonas de 8x8, islas, orden de turnos). Ya incluye los cambios de `fase2c` |
| `fase2b.sql` | `salir_sala` nueva: abandonar una partida empezada = quedar eliminado |
| `fase2c.sql` | Mapa de 8x16 para 2 jugadores (solo hace falta si ya se había ejecutado la primera versión de `fase2.sql`) |

**Proyecto nuevo desde cero:** ejecutar `fase1.sql`, `fase2.sql` y `fase2b.sql`, en ese orden.
