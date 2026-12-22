#!/bin/sh
set -eu

log() {
    printf '%s startup %s\n' "$(date -u +%FT%TZ)" "$*" >&2
}

if [ -r /app/build-revision ]; then
    revision=$(cat /app/build-revision)
    case "$revision" in
        *[!0-9a-f]*) ;;
        *) if [ "${#revision}" = 40 ]; then log "build_revision=$revision"; fi ;;
    esac
fi

snapshot() {
    metrics=$(awk -v proc="/proc/$JAVA_PID" -f /app/metrics.awk 2>/dev/null) || metrics="metrics=unavailable"
    observer=unavailable
    if [ -r "$dir/observer" ]; then
        read -r observer < "$dir/observer" || observer=unavailable
    fi
    # Separate stdout witness for stderr-only JVM dump transport.
    printf '%s startup elapsed_s=%s observer=%s %s\n' "$(date -u +%FT%TZ)" "$elapsed" "$observer" "${metrics:-metrics=unavailable}"
    # Aggregate bounded JVM logs without forwarding arbitrary lines.
    awk '
        /GC\(.*Pause/ && $NF ~ /^[0-9.]+ms$/ {gc++; if ($NF+0>g) g=$NF+0}
        /Safepoint .*Total:/ && $NF=="ns" {sp++; if ($(NF-1)+0>s) s=$(NF-1)+0}
        END {printf "gc_pauses=%d max_gc_ms=%.3f safepoints=%d max_safepoint_ms=%.3f\n",gc,g,sp,s/1000000}
    ' "$dir"/vm.log* 2>/dev/null | while IFS= read -r line; do log "$line"; done
}

LISTEN_PORT="${X_ZOHO_CATALYST_LISTEN_PORT:-9000}"
case "$LISTEN_PORT" in *[!0-9]*) exit 2;; esac
# A bind deadline is for already migrated services only. Zero disables it.
deadline=${GG_BIND_TIMEOUT_SECONDS:-0}
case "$deadline" in *[!0-9]*|??????*) log "invalid bind timeout"; exit 2;; esac
sed "s/__LISTEN_PORT__/${LISTEN_PORT}/g" /etc/nginx/nginx-zoho.conf > /tmp/nginx-zoho.conf
nginx -e stderr -t -c /tmp/nginx-zoho.conf
nginx -e stderr -c /tmp/nginx-zoho.conf -g 'daemon off;' &
NGINX_PID=$!
log "nginx pid=$NGINX_PID port=$LISTEN_PORT"
export SERVER_PORT=8080 SERVER_ADDRESS=127.0.0.1

# Cap the sizing input even if the JVM sees the host instead of AppSail's 1 GiB.
set -- -XX:MaxRAM=1024m -XX:MaxRAMPercentage=70.0 -XX:TieredStopAtLevel=1
watch=0
if [ "${GG_STARTUP_DIAGNOSTICS:-false}" = true ]; then
    dir=$(mktemp -d /tmp/gg-startup.XXXXXX)
    touch "$dir/watch"
    watch=1
    set -- "$@" "-javaagent:/app/observer.jar=$dir" \
        "-Xlog:gc,safepoint:file=$dir/vm.log:time,uptime,tags:filecount=2,filesize=256K"
fi

/opt/java/openjdk/bin/java "$@" -jar /app/app.jar &
JAVA_PID=$!
log "java pid=$JAVA_PID port=$SERVER_PORT diagnostics=$watch"

cleanup() {
    trap '' TERM INT
    if [ "$watch" = 1 ]; then rm -f "$dir/watch"; fi
    kill -TERM "$JAVA_PID" "$NGINX_PID" 2>/dev/null || :
    # A stalled JVM may not run shutdown hooks. Bound cleanup as well.
    grace=30
    while [ "$grace" -gt 0 ] && { kill -0 "$JAVA_PID" 2>/dev/null || kill -0 "$NGINX_PID" 2>/dev/null; }; do
        sleep 1
        grace=$((grace - 1))
    done
    if [ "$grace" -eq 0 ]; then
        log "shutdown grace expired"
        kill -KILL "$JAVA_PID" "$NGINX_PID" 2>/dev/null || :
    fi
    wait "$JAVA_PID" "$NGINX_PID" 2>/dev/null || :
    log "supervisor shutdown complete"
}
trap cleanup EXIT
trap 'log "termination requested"; exit 143' TERM INT

read -r start _ < /proc/uptime
start=${start%.*}
next=0
while kill -0 "$JAVA_PID" 2>/dev/null && kill -0 "$NGINX_PID" 2>/dev/null; do
    if [ "$watch" = 1 ] || [ "$deadline" -gt 0 ]; then
        read -r now _ < /proc/uptime
        elapsed=$((${now%.*} - start))
    fi
    # Stop checking forever after the first bind. A later DB or Redis outage
    # should affect readiness without restarting a running application.
    if [ "$deadline" -gt 0 ]; then
        if nc -z -w 1 127.0.0.1 "$SERVER_PORT" 2>/dev/null; then
            log "tomcat listening elapsed_s=$elapsed"
            deadline=0
        elif [ "$elapsed" -ge "$deadline" ]; then
            log "startup bind deadline expired elapsed_s=$elapsed exit=124"
            if [ "$watch" = 1 ]; then snapshot; fi
            exit 124
        fi
    fi
    if [ "$watch" = 1 ]; then
        reason=
        if [ "$elapsed" -ge 180 ]; then
            reason=timeout
        elif wget -Y off -q -T 1 -O - http://127.0.0.1:$SERVER_PORT/actuator/health/readiness 2>/dev/null |
            grep -q '"status"[[:space:]]*:[[:space:]]*"UP"'; then
            reason=ready
        fi
        if [ -n "$reason" ]; then
            rm -f "$dir/watch"
            watch=0
            log "watchdog=$reason elapsed_s=$elapsed action=stop_sampling java_pid=$JAVA_PID"
            snapshot
        elif [ "$elapsed" -ge "$next" ]; then
            snapshot
            next=$((elapsed + 10))
        fi
    fi
    sleep 1
done

if ! kill -0 "$JAVA_PID" 2>/dev/null; then
    child=java
    pid=$JAVA_PID
else
    child=nginx
    pid=$NGINX_PID
fi
status=0
wait "$pid" || status=$?
log "$child (pid $pid) exited with status $status"
exit "$status"
