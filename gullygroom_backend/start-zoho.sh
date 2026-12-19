#!/bin/sh
set -eu

log() {
    printf '%s startup %s\n' "$(date -u +%FT%TZ)" "$*" >&2
}

# Allow only numeric counters from known controller files.
sample() {
    for file in $counters; do
        [ -r "$file" ] || continue
        awk -v name="${file##*/}" '
            NF==1 && $1 ~ /^(max|-?[0-9]+)$/ {print name "=" $1}
            name=="cpu.max" && $1 ~ /^(max|[0-9]+)$/ && $2 ~ /^[0-9]+$/ {print "quota=" $1, "period=" $2}
            $1 ~ /^(usage_usec|nr_periods|nr_throttled|throttled_usec|throttled_time|low|high|max|oom|oom_kill|oom_group_kill|under_oom)$/ && $2 ~ /^[0-9]+$/ {print name "." $1 "=" $2}
        ' "$file" 2>/dev/null || :
    done
}

snapshot() {
    log "cgroup=$version $(sample | tr '\n' ' ')"
    # Aggregate bounded JVM logs without forwarding arbitrary lines.
    awk '
        /GC\(.*Pause/ && $NF ~ /^[0-9.]+ms$/ {gc++; if ($NF+0>g) g=$NF+0}
        /Safepoint .*Total:/ && $NF=="ns" {sp++; if ($(NF-1)+0>s) s=$(NF-1)+0}
        END {printf "gc_pauses=%d max_gc_ms=%.3f safepoints=%d max_safepoint_ms=%.3f\n",gc,g,sp,s/1000000}
    ' "$dir"/vm.log* 2>/dev/null | while IFS= read -r line; do log "$line"; done
}

LISTEN_PORT="${X_ZOHO_CATALYST_LISTEN_PORT:-9000}"
case "$LISTEN_PORT" in *[!0-9]*) exit 2;; esac
sed "s/__LISTEN_PORT__/${LISTEN_PORT}/g" /etc/nginx/nginx-zoho.conf > /tmp/nginx-zoho.conf
nginx -e stderr -t -c /tmp/nginx-zoho.conf
nginx -e stderr -c /tmp/nginx-zoho.conf -g 'daemon off;' &
NGINX_PID=$!
log "nginx pid=$NGINX_PID port=$LISTEN_PORT"

export SERVER_PORT=8080 SERVER_ADDRESS=127.0.0.1
set -- -XX:MaxRAMPercentage=70.0 -XX:TieredStopAtLevel=1
watch=0
if [ "${GG_STARTUP_DIAGNOSTICS:-false}" = true ]; then
    dir=$(mktemp -d /tmp/gg-startup.XXXXXX)
    touch "$dir/watch"
    watch=1
    set -- "$@" "-javaagent:/app/observer.jar=$dir" \
        "-Xlog:gc,safepoint:file=$dir/vm.log:time,uptime,tags:filecount=2,filesize=256K"
    root=/sys/fs/cgroup
    if [ -f "$root/cgroup.controllers" ]; then
        version=2
        counters="$root/cpu.max $root/cpu.stat $root/memory.max $root/memory.current $root/memory.peak $root/memory.events"
    else
        version=1
        cpu=$root/cpu
        [ -d "$cpu" ] || cpu=$root/cpu,cpuacct
        mem=$root/memory
        counters="$cpu/cpu.cfs_quota_us $cpu/cpu.cfs_period_us $cpu/cpu.stat $root/cpuacct/cpuacct.usage
            $mem/memory.limit_in_bytes $mem/memory.usage_in_bytes $mem/memory.max_usage_in_bytes
            $mem/memory.failcnt $mem/memory.oom_control"
    fi
fi

/opt/java/openjdk/bin/java "$@" -jar /app/app.jar &
JAVA_PID=$!
log "java pid=$JAVA_PID port=8080 diagnostics=$watch"

cleanup() {
    trap '' TERM INT
    if [ "$watch" = 1 ]; then rm -f "$dir/watch"; fi
    kill -TERM "$JAVA_PID" "$NGINX_PID" 2>/dev/null || :
    wait "$JAVA_PID" "$NGINX_PID" 2>/dev/null || :
    log "supervisor shutdown complete"
}
trap cleanup EXIT
trap 'log "termination requested"; exit 143' TERM INT

read -r start _ < /proc/uptime
start=${start%.*}
next=0
while kill -0 "$JAVA_PID" 2>/dev/null && kill -0 "$NGINX_PID" 2>/dev/null; do
    if [ "$watch" = 1 ]; then
        read -r now _ < /proc/uptime
        elapsed=$((${now%.*} - start))
        reason=
        if [ "$elapsed" -ge 180 ]; then
            reason=timeout
        elif wget -Y off -q -T 1 -O - http://127.0.0.1:8080/actuator/health/readiness 2>/dev/null |
            grep -q '"status"[[:space:]]*:[[:space:]]*"UP"'; then
            reason=ready
        fi
        if [ -n "$reason" ]; then
            rm -f "$dir/watch"
            watch=0
            log "watchdog=$reason elapsed_s=$elapsed"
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
