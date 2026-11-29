# CLAUDE.md

@AGENTS.md

## Solo para Claude Code

- **Al empezar** (cuenta, PC o sesión nueva): el estado del proyecto, las trampas de este PC y de producción y la forma de trabajar con Miguel **no están aquí**, porque el repositorio es público. Están en la memoria local de Claude Code: leer `MEMORY.md`, después `nx-time-estado.md` y `nx-time-trabajar-con-miguel.md`, comprobarlo con `git log -3` y `gh pr list`, y contarle a Miguel el paso siguiente.
- **Si la memoria está vacía**, no empezar a trabajar: decírselo a Miguel. La memoria va por la ruta de la carpeta, así que se queda atrás al mover o renombrar el repositorio, o en otro PC; hay copia de seguridad fuera del repositorio.
- **Al cerrar cada tarea**, reescribir `nx-time-estado.md` (no ampliarla). Una trampa nueva: si es del código y no tiene nada privado, en el `AGENTS.md` de su módulo, por PR; si es de este PC, de producción o de las cuentas, en la memoria.
- **Responder siempre en español**: también los avisos entre herramientas y las descripciones de los comandos.
- `AGENTS.md` es la fuente única: los cambios van allí. Cada módulo tiene el suyo, que se carga al tocar sus ficheros. No ampliar el de la raíz por encima de unas 120 líneas.
- Los heredoc de la herramienta Bash se comen las barras invertidas: los guiones se escriben con Write en el scratchpad.
