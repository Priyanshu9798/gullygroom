# Resolve the process's own hierarchy, including combined v1 controller mounts,
# delegated roots and cgroup namespaces. Do not log mount or membership paths.
function readone(path,    line,ok) {
    ok = (getline line < path)
    close(path)
    return ok > 0 ? line : ""
}
function field(path,n,    a,v) {
    split(readone(path),a," ")
    v=a[n]
    return v ~ /^(max|-?[0-9]+)$/ ? v : "unavailable"
}
function counter(path,key,   line,a,result) {
    result="unavailable"
    while ((getline line < path)>0) {
        split(line,a," ")
        if (a[1]==key && a[2] ~ /^[0-9]+$/) {result=a[2];break}
    }
    close(path)
    return result
}
function resolve(c,    i,p,r,m) {
    for(i=1;i<=mounts;i++) {
        if (!(c in member) || !index(opts[i],"," c ",")) continue
        p=member[c]; r=base[i]; m=mount[i]
        if (p==r || p=="/") return m
        if (r=="/") return m p
        if (index(p,r "/")==1) return m substr(p,length(r)+1)
        # Namespace-relative membership below a bind-mounted hierarchy.
        return m p
    }
    return ""
}
function show(key,v) {printf " %s=%s",key,(v=="" ? "unavailable" : v)}
BEGIN {
    while ((getline line < (proc "/cgroup"))>0) {
        split(line,a,":")
        if (a[3] !~ /^\// || a[3] ~ /\/\.\.(\/|$)/) continue
        if (a[1]=="0" && a[2]=="") member["unified"]=a[3]
        n=split(a[2],cs,",")
        for (i=1;i<=n;i++) member[cs[i]]=a[3]
    }
    while ((getline line < (proc "/mountinfo"))>0) {
        split(line,s," - "); split(s[1],a," "); split(s[2],b," ")
        if (b[1]!="cgroup" && b[1]!="cgroup2") continue
        mounts++
        mount[mounts]=prefix a[5]; base[mounts]=a[4]
        opts[mounts]="," (b[1]=="cgroup2" ? "unified" : b[3]) ","
    }
    u=resolve("unified"); c=resolve("cpu"); m=resolve("memory"); ac=resolve("cpuacct")
    show("cgroup",u ? (c || m ? "hybrid" : "2") : (c || m || ac ? "1" : "unavailable"))
    if (c) {
        show("quota_us",field(c "/cpu.cfs_quota_us",1))
        show("period_us",field(c "/cpu.cfs_period_us",1))
        show("throttled_ns",counter(c "/cpu.stat","throttled_time"))
    } else if (u) {
        c=u
        show("quota_us",field(u "/cpu.max",1)); show("period_us",field(u "/cpu.max",2))
        show("usage_us",counter(u "/cpu.stat","usage_usec"))
        show("throttled_us",counter(u "/cpu.stat","throttled_usec"))
    } else show("cpu","unavailable")
    if (ac) show("usage_ns",field(ac "/cpuacct.usage",1))
    if (c) {
        show("periods",counter(c "/cpu.stat","nr_periods"))
        show("throttled",counter(c "/cpu.stat","nr_throttled"))
    }
    if (m) {
        show("limit",field(m "/memory.limit_in_bytes",1))
        show("current",field(m "/memory.usage_in_bytes",1))
        show("peak",field(m "/memory.max_usage_in_bytes",1))
        show("failcnt",field(m "/memory.failcnt",1))
        show("under_oom",counter(m "/memory.oom_control","under_oom"))
        show("oom_kill",counter(m "/memory.oom_control","oom_kill"))
    } else if (u) {
        show("limit",field(u "/memory.max",1)); show("current",field(u "/memory.current",1))
        show("peak",field(u "/memory.peak",1))
        split("low high max oom oom_kill oom_group_kill",events," ")
        for (i=1;i<=6;i++) show(events[i],counter(u "/memory.events",events[i]))
    } else show("memory","unavailable")
    stat=readone(proc "/stat"); sub(/^.*\) /,"",stat); split(stat,f," ")
    show("state",f[1]); show("utime_ticks",f[12]); show("stime_ticks",f[13])
    show("threads",f[18]); show("leader_cpu",f[37]); show("policy",f[39])
    show("rss_kb",counter(proc "/status","VmRSS:"))
    show("leader_voluntary",counter(proc "/status","voluntary_ctxt_switches:"))
    show("leader_involuntary",counter(proc "/status","nonvoluntary_ctxt_switches:"))
    show("leader_runtime_ns",field(proc "/schedstat",1))
    show("leader_wait_ns",field(proc "/schedstat",2))
    show("leader_slices",field(proc "/schedstat",3))
    print ""
}
