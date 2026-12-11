#!/bin/bash
# shot.sh view [view...]: renders views to /tmp/ws/shots (env: COVER, SYS, KIND)
cd /tmp/ws && java -cp out:/opt/gradle-8.14.3/lib/kotlin-stdlib-2.0.21.jar ShotKt "$@" 2>&1 | grep -v Picked && EGL_PLATFORM=surfaceless python3 replay.py trace.bin /tmp/ws/shots 2>&1 | grep -v "^saved"
