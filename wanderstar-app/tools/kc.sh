#!/bin/bash
# Compiles Wanderstar's pure-Kotlin core plus the desktop tools into /tmp/ws/out
L=/opt/gradle-8.14.3/lib
CP=$(ls $L/kotlin-compiler-embeddable-*.jar $L/kotlin-stdlib-2*.jar $L/kotlin-script-runtime-*.jar $L/kotlin-reflect-*.jar $L/trove4j*.jar $L/kotlinx-coroutines-core-jvm-*.jar $L/annotations-24*.jar | tr '\n' ':')
S=/home/claude/countdown-app/wanderstar-app/app/src/main/java/com/wanderstar/app
CORE=""
for f in $S/*.kt; do
  if grep -q "^import android\." $f; then continue; fi
  CORE="$CORE $f"
done
rm -rf /tmp/ws/out
java -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler $CORE /tmp/ws/tools/*.kt -d /tmp/ws/out -no-stdlib -cp $L/kotlin-stdlib-2.0.21.jar -nowarn 2>&1 | grep -v "Picked up"
exit 0
