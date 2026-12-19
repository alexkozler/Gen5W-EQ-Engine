#!/system/bin/sh
# Sourced only by HMG-API services. State belongs to the mod, settings to
# Android's app folder. Never recreate the mod folder after an uninstall.
M=$HMGAPI_MOD_DIR
D=$M/var
S=$D/state
LAB=$D/lab
APPD=${EQE_TEST_ROOT:-}/data/data/com.eqengine.app/eqengine
SET=$APPD/settings
SHARE=$APPD/share
# where the settings folder really is (set_put): no link anywhere on the way
SET_REAL=/data/data/com.eqengine.app/eqengine/settings
[ -n "$EQE_TEST_ROOT" ] && SET_REAL=$(cd -P "$EQE_TEST_ROOT" && pwd -P)$SET_REAL
APPROOT=${EQE_TEST_ROOT:-}/data/data/com.eqengine.app
HMGAPID=${EQE_HMGAPID:-/system/bin/hmgapid}
SYSL=${EQE_TEST_ROOT:-}/system/lib
VHQLIB=$M/lib/libaudio-resampler.so
VHQSUM=$M/conf/libaudio-resampler.md5
CPW=$M/lib/eqe_cpwatch.so
CPWSUM=$M/conf/eqe_cpwatch.md5
CPW_MD5S=$M/conf/carplay.md5

# A stock or third-party library can have the same basename. Only count
# the mod's own path, including an older mapping retained across an update.
mod_mapped() {
    [ -f "$PROC/$1/maps" ] || return 1
    while read -r _ma _mp _mo _md _mi _mf; do
        case "$_mf" in
            "$2"|"$2 (deleted)") return 0 ;;
        esac
    done < "$PROC/$1/maps"
    return 1
}
vhq_mapped() { mod_mapped "$1" "$VHQLIB"; }

put_setting() {
    # the app may change its own folders at any moment: from inside the folder itself (the shell's
    # current folder stays that folder whatever its name points to later), and only when no part of
    # its path is a link
    ( cd -P "$SET" 2>/dev/null && [ "$(pwd -P)" = "$SET_REAL" ] && mv $S/.set_put.$$ "./$1" ) || { rm -f $S/.set_put.$$; return 1; }
    return 0
}
# HMG-API: its "effects" change has put EQ Engine's filter into Android's effects list on disk
efx_listed() {
    [ -f "$1" ] || return 1
    while read -r _ll _lr; do
        [ "$_ll" = path ] && [ "$_lr" = /system/lib/soundfx/libeqengine.so ] && return 0
    done < "$1"
    return 1
}

# "effects" is applied on disk by HMG-API. Refuse a missing or rolled-back entry.
check_effects() {
    if [ ! -f $LIB ]; then
        NM_STATE=refused; NM_REASON="the filter library is not in /system/lib/soundfx: HMG-API has not applied the mod yet (Apply changes, parked)"; NM_PHASE=refused
    elif ! efx_listed "$TARGET"; then
        NM_STATE=refused; NM_REASON="EQ Engine's filter is not in Android's effects list: HMG-API has not applied the mod yet, or its audio guard took the effects out after audio crashes (HMG-API's app says which)"; NM_PHASE=refused
    else
        PHASE=applied
        [ $FRESH = 1 ] && PHASE=installed
        echo "$BID $PHASE" > $S/lastboot
        up_at
        T_MOUNT=$UP_AT
    fi
}

# HMG-API: a new mod folder (an install or an update; HMG-API makes a new one each time, as the
# NEMESIS package's install starts state/ over) turns EQ on CarPlay on, as the NEMESIS install does,
# unless the app's settings say it is off (cp_eq=0)
first_install() {
    [ -f $S/installed ] && return 0
    echo "$VER" > $S/installed
    chmod 644 $S/installed
    _cpeq=1
    if [ -f $SET/current.txt ] && [ ! -L $SET/current.txt ]; then
        while IFS='=' read -r _ck _cv; do
            [ "$_ck" = cp_eq ] && [ "$_cv" = 0 ] && _cpeq=0
        done < $SET/current.txt
    fi
    if [ $_cpeq = 1 ]; then
        _cpo=$(EQE_CPW_NOTIFY=1 ${CPW_CMD%cpwboot}cpwatch 1 2>/dev/null)
        while read -r _cpl; do
            case "$_cpl" in
                "EQE_CPW "*) event "EQ on CarPlay (new install): ${_cpl#EQE_CPW }" ;;
            esac
        done <<EOL
$_cpo
EOL
    else
        event "EQ on CarPlay (new install): off in the settings"
    fi
}

# The car is in P (HMG-API's gear.park reading, 1). On the Creta Electric the car answers P only
# once it is switched on (READY): before that the reading is 0. With NEMESIS there is no reading:
# the owner is asked to be parked, as before.
# No reading yet ("-", or HMG-API's vehicle service not up: it starts a little after the head
# unit, and the first read after a start can miss its 3 s) is asked again, up to about 15 s, and
# is never taken for P. PARK_WHY then says which of the two it was.
in_park() {
    _ip_n=0
    while :; do
        _ip=$("$HMGAPID" vehicle gear.park 2>/dev/null)
        set -- $_ip
        if [ "$1" = gear.park ]; then
            [ "$2" = 1 ] && return 0
            [ "$2" = 0 ] && { PARK_WHY=$PARK_NOT; return 1; }
        fi
        _ip_n=$((_ip_n + 1))
        [ "$_ip_n" -ge 6 ] && { PARK_WHY=$PARK_UNKNOWN; return 1; }
        sleep 3
    done
}
PARK_NOT="Shift to P first, with the car switched on (READY). Restarting audio also restarts the rear camera service."
PARK_UNKNOWN="HMG-API can't read the gear yet. Leave the car on (READY) in P and try again in a minute."
PARK_WHY=$PARK_NOT

# Field 22 of /proc/PID/stat identifies this instance even if the PID is reused.
# The comm in parentheses can contain spaces.
restart_instance() {
    read -r _ri_line < "$PROC/$P/stat" || return 1
    set -- ${_ri_line##*) }
    case "${20}" in ''|*[!0-9]*) return 1 ;; esac
    echo "${20}"
}

# Never retry while about to signal. A shift, unreadable gear or replaced
# process invalidates the original request, including escalation after TERM.
restart_ready() {
    _rr_gear=$("$HMGAPID" vehicle gear.park 2>/dev/null) || _rr_gear=""
    if [ "$_rr_gear" = "gear.park 1" ] && [ "$(restart_instance)" = "$_rr_instance" ]; then
        return 0
    fi
    echo EQE_WAIT
    echo "Restart interrupted. Check that the car is in P and the audio server is ready."
    return 1
}

identify_server() {
    _rr_instance=$(restart_instance) || { echo "Cannot identify the audio server"; return 1; }
    [ "$(ms_pid)" = "$P" ] || { echo "The audio server changed"; return 1; }
}
before_quality() {
    [ -n "$1" ] || return 0
    _rr_quality=$(getprop af.resampler.quality)
    _rr_vhq=0
    [ -f $S/vhq_load ] && _rr_vhq=1
    restart_ready || return 1
}
before_term() {
    if ! restart_ready; then
        if [ -n "$1" ]; then
            setprop af.resampler.quality "$_rr_quality"
            if [ "$_rr_vhq" = 1 ]; then
                echo 1 > $S/vhq_load; chmod 644 $S/vhq_load
            else
                rm -f $S/vhq_load
            fi
        fi
        return 1
    fi
    uptime_s > $S/expected_restart
}
after_term() {
    uptime_s > $S/last_restart
    chmod 644 $S/last_restart
}

# HMG-API: both of the CarPlay app's libraries are builds EQ on CarPlay was checked on
# (conf/carplay.md5: "<file> <md5>" lines, the list the mod's hook code goes by too). CPL_WHY says
# which one is not, else it is empty.
cpw_libs_known() {
    CPL_WHY=""
    for _kl in libCarPlayAndroid.so libCarPlayAudio.so; do
        _km=$(md5of $SYSL/$_kl)
        _kok=0
        if [ -f $CPW_MD5S ]; then
            while read -r _kn _kv _krest; do
                [ "$_kn" = "$_kl" ] && [ "$_kv" = "$_km" ] && _kok=1
            done < $CPW_MD5S
        fi
        [ $_kok = 1 ] || { CPL_WHY="$_kl is not a build EQ on CarPlay was checked on (md5 ${_km:-none})"; return 1; }
    done
    return 0
}

# HMG-API's "cpwatch 1" (after the checks above): the CarPlay app's libraries are builds the layer
# was checked on, and the choice is recorded for the app's next start, when the mod's hook loads the
# layer. Nothing is restarted and nothing is laid over.
hook_enable() {
    cpw_libs_known || { cpw_refuse "$CPL_WHY"; return 1; }
    _cpp=$(cp_pid)
    _cu=""
    [ -n "$_cpp" ] && _cu=$(cp_uid $_cpp)
    case "$_cu" in
        ''|*[!0-9]*) _cu=1000 ;;
    esac
    echo "1 $(md5of $CPW_T) $_cu" > $CPW_WANT.tmp && mv $CPW_WANT.tmp $CPW_WANT
    chmod 644 $CPW_WANT
    rm -f $CPW_RS
    [ -n "$_cpp" ] && echo "EQE_CPW_NOTE the CarPlay app (pid $_cpp) has $(cp_conn $_cpp) now"
    if [ -n "$_cpp" ] && cpw_in $_cpp; then
        # turned off and on again while the app runs with the layer: its EQ follows the switch at once
        cpw_state on $_cpp "watching (still loaded since the CarPlay app started; turned on again)"
        cpw_result "on: still loaded in the CarPlay app (pid $_cpp). Nothing was restarted"
        return 0
    fi
    cpw_state pending "" "on from the CarPlay app's next start (the next car start)"
    cpw_result "on from the CarPlay app's next start; restart the car (parked) to start it. Nothing was restarted now"
}

# HMG-API's part of the car start: the checks, and the notes folder for the layer (as the CarPlay
# app's user). The mod's hook loads the layer when the app loads its JNI library. $1 = that user.
hook_prepare() {
    cpw_file_ok || { cpw_boot_fail "the CarPlay watch failed its check"; return 1; }
    cpw_libs_known || { cpw_boot_fail "$CPL_WHY (a software update?)"; return 1; }
    _bp=$(cp_pid)
    if [ -n "$_bp" ] && ! cpw_in $_bp && maps_has $_bp ${CPW_T##*/}; then
        cpw_state pending "" "on from the CarPlay app's next start (it had already loaded its library without the layer)"
        cpw_result "not loaded at this start: the CarPlay app (pid $_bp) had already loaded its library; on from its next start"
        return 0
    fi
    if [ -z "$_bp" ] || ! cpw_in $_bp; then
        rm -rf $CPW_D.prev
        [ -d $CPW_D ] && mv $CPW_D $CPW_D.prev
    fi
    mkdir $CPW_D 2>/dev/null
    if chown $1:$1 $CPW_D 2>/dev/null; then
        chmod 755 $CPW_D
    else
        chmod 777 $CPW_D
    fi
    rm -f $CPW_RS
    cpw_state waiting "" "the mod's hook loads it when the CarPlay app loads its JNI library"
    cpw_result "set for this car start: the mod's hook loads it when the CarPlay app loads its JNI library (uptime $(uptime_s))"
}


# Register these after act.sh has defined the NEMESIS defaults. The hook
# never mounts, copies or restarts the CarPlay app's library.
host_actions() {
    cpw_enable() { hook_enable; }
    cpw_prepare() { hook_prepare "$1"; }
    cpw_in() { mod_mapped "$1" "$CPW"; }
    cpw_mounted() { [ -f "$CPW_WANT" ]; }
    cpw_factory() { return 0; }
    cpw_copy() { return 0; }
    cpw_mount() { return 0; }
    cpw_unmount() { return 0; }
    cpw_relay() { return 0; }
    cpe_share() { return 0; }
    cpw_takeoff() {
        rm -f $CPW_WANT $CPW_RS
        # HMG-API: the hook loads nothing at the app's next start; the app is never restarted for it
        _tn="$2; taken off (the CarPlay app's next start is without it)"
        [ -n "$1" ] && [ -d $PROC/$1 ] && _tn="$_tn; the CarPlay app running now (pid $1) keeps it until then, its EQ passing the music through"
        cpw_state failed "" "$_tn"
        cpw_result "taken off: $_tn"
        cpw_fail_note "$2"
        return 0
    }
}
save_logs() {
    # the mod's services' logs (hmgapid keeps them)
    for f in $SYS/data/hmgapi/logs/eq-engine/*.log $SYS/data/hmgapi/logs/eq-engine/*.log.1; do
        [ -f "$f" ] && save_cp "$f" "hmgapi_${f##*/}.txt"
    done
}
save_files() {
    ls -l $M $M/lib $M/conf $M/bin $D $S $SET $SHARE $SYSL/soundfx/libeqengine.so $VHQLIB $CPW > files.txt 2>&1
}
start_boot() {
    # the mod's boot service, through hmgapid (it stops the old one's whole group first)
    "$HMGAPID" service-restart eq-engine boot > /dev/null 2>&1
}
start_hold() {
    LD_LIBRARY_PATH=/vendor/lib:/system/lib CLASSPATH=$_apk $APP_PROCESS -Djava.library.path=/vendor/lib:/system/lib /system/bin com.eqengine.app.Hold $HOLD_D $HOLD_MAX "$@" < /dev/null > $HOLD_D/out.txt 2>&1 &
}
hold_apk() {
    [ -f "$M/app/EQEngine.apk" ] && echo "$M/app/EQEngine.apk"
}
rate_log() {
    log -p i -t EQEngine "output: $1" >/dev/null 2>&1 || :
}


boot_paths() {
    LIB=$SYSL/soundfx/libeqengine.so
    OURS=""
    KEEP_CMD="sh $M/bin/act.sh keep"
    CPW_CMD="sh $M/bin/act.sh cpwboot"
    [ -n "$EQE_KEEP_CMD" ] && KEEP_CMD=$EQE_KEEP_CMD
    [ -n "$EQE_CPW_CMD" ] && CPW_CMD=$EQE_CPW_CMD
    return 0
}

# The app and the audio server traverse the mod directory. Only the two
# runtime libraries need to be readable outside the service.
share_libraries() {
    chmod 711 "$M" "$M/lib"
    chmod 644 "$VHQLIB" "$CPW"
}

# End-of-file marker. An incomplete adapter must never select the mount path.
HOST=hmgapi
