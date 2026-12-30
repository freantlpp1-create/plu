# Elements (Paper 1.21.11, Java 21)

## Get the .jar
Online: upload this folder to a new GitHub repository, open Actions, run "build", download the Elements artifact.
Or on a computer with Maven: `mvn package` (output in target/).
Put the jar in your server's plugins folder and restart.

## Commands
- /element info, /element list
- /element (operator: menu to switch your own element)
- /element set <player> <element>, /element reroll <player> (operator)
- /team invite, accept, leave, list (vanilla team command: /minecraft:team)
- /essence
- /bind (choose keys), /ability 1-4, /invis (Illusion)

Server plugins cannot read arbitrary keyboard keys, so /bind offers key actions the server can see.
All icons, particles and sounds are vanilla. No resource pack is needed.

Source has not yet been compiled against Paper. If the build fails, send the error log back.
