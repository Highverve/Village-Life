# Shared build settings for the mods in this repo, sourced by each mod's build.sh (Git Bash on Windows).
# Override any of these by setting the variable before building, e.g.  MC_LIBS=/d/mc/libraries ./build.sh
#   JDK      folder holding javac and jar (a Java 21 JDK); defaults to $JAVA_HOME/bin
#   MC_LIBS  the vanilla launcher's libraries folder, with NeoForge 21.1.267 installed into it
#   MC_MODS  a mods folder holding the optional compile-time mods (Jade, Waystones) for villages_rebuilt
ROAMING="$(cygpath -u "${APPDATA:-$HOME/AppData/Roaming}")"
if [ -z "${JDK:-}" ]; then
  if [ -n "${JAVA_HOME:-}" ]; then JDK="$(cygpath -u "$JAVA_HOME")/bin"; else JDK="$(dirname "$(command -v javac)")"; fi
fi
: "${MC_LIBS:=$ROAMING/.minecraft/libraries}"
: "${MC_MODS:=$ROAMING/.minecraft-neoforge/mods}"
LB="$MC_LIBS"              # for find
LW="$(cygpath -m "$MC_LIBS")" # for javac's classpath
