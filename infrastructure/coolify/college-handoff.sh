#!/bin/sh
# Author: Tinashe K
# Coolify removes the Compose project between these two commands. Keep serving
# from separately named, private workers throughout the change of ownership.
set -eu
phase=${1:?prepare or finish}
project=${2:?College TEST project identifier}
[ "$project" = kflr1h6n506qiqw8z1562ksq ] || exit 2
gateway=emhare-college-api-gateway-1
manifest=./docker-compose.coolify.college.yml
owner=zw.ac.uz.emhare.handoff
services="academic-setup-service accommodation-service admissions-service assessment-results-service communications-service core-identity-service dining-service documents-reporting-service exams-timetabling-service finance-service notifications-service student-records-service"
fail() { echo "College handoff halted. $*" >&2; exit 1; }
build_compose() {
    docker compose -f "$manifest" --env-file /artifacts/build-time.env --project-name "$project" "$@"
}
registry() {
    # The discovery URL stays inside the existing gateway container.
    docker exec "$gateway" sh -ec '
        curl -fsS --max-time 8 -H "Accept: application/xml" -X "$1" "${EUREKA_DEFAULT_ZONE%/}/$2"
    ' registry "$1" "$2"
}
snapshot() {
    xml=$(registry GET apps) || return 1
    printf '%s\n' "$xml" | awk -F'[<>]' '
        /<instanceId>/ {id=$3} /<hostName>/ {host=$3} /<status>/ {status=$3}
        /<\/instance>/ {print host, id, status; host=id=status=""}
    '
}
instance() {
    printf '%s\n' "$members" | awk -v hostname="$1" -v state="$2" '
        $1==hostname && $3==state {print $2; found++}
        END {if(found!=1)exit 1}'
}
public_ready() {
    home=$(docker exec "$gateway" curl -fsS --max-time 8 http://127.0.0.1:8080/api/communications/public/home) || return 1
    printf '%s\n' "$home" | grep -Eq '"latestNews"[[:space:]]*:[[:space:]]*\[' &&
        printf '%s\n' "$home" | grep -Eq '"importantLinks"[[:space:]]*:[[:space:]]*\['
}
managed_ready() {
    for service in $services; do
        active=$(docker ps -q --filter "label=com.docker.compose.project=$project" --filter "label=com.docker.compose.service=$service")
        [ -n "$active" ] || fail "Missing managed $service."
        state=$(docker inspect --format '{{.State.Health.Status}} {{index .Config.Labels "org.opencontainers.image.revision"}}' "$active")
        [ "${state%% *}" = healthy ] || fail "Expected a healthy $service in the TEST project."
        if [ "$phase" = finish ]; then
            printf '%s\n' "$images" | grep -Fxq "${project}_$service:${state#* }" ||
                fail "Managed revision does not match the release for $service."
        fi
    done
}
owned() {
    docker inspect --format '{{index .Config.Labels "zw.ac.uz.emhare.handoff"}} {{index .Config.Labels "org.opencontainers.image.revision"}} {{.State.Running}}' "$1"
}
# On a retry the temporary fleet can be one release behind the new managed images.
# Only resume a complete fleet owned by this project and registered at one revision.
verify_handoff() {
    handoff_revision=
    for service in $services; do
        name=emhare-handoff-$service
        identifier=$(instance "$name" UP) || fail "Missing or ambiguous $name."
        handoff_revision=${handoff_revision:-${identifier#*:}}
        [ "${#handoff_revision}" -eq 40 ] || fail "Invalid handoff revision."
        case "$handoff_revision" in *[!0-9a-f]*) fail "Invalid handoff revision." ;; esac
        [ "$identifier" = "$name:$handoff_revision" ] &&
            [ "$(owned "$name")" = "$project $handoff_revision true" ] &&
            [ "$(docker inspect --format '{{index .Config.Labels "com.docker.compose.project"}}' "$name")" = "$project-handoff" ] ||
            fail "Check the handoff owner and image revision for $service."
    done
}
initialise_key() {
    # Create once on the College host. Never pass key bytes through Compose or logs.
    docker run --rm --network none --read-only --user 0:0 \
        --mount type=volume,src="$1",dst=/keys \
        --entrypoint /bin/sh "${info%% *}" -ec '
            umask 077
            if [ ! -e "/keys/$1" ]; then
                tmp=$(mktemp /keys/.new.XXXXXX)
                head -c 32 /dev/urandom > "$tmp"
                chown 10001:10001 "$tmp"
                chmod 400 "$tmp"
                ln "$tmp" "/keys/$1"
                rm "$tmp"
            fi
            test "$(wc -c < "/keys/$1")" -eq 32
        ' init-key "$2"
}
# Keep one authenticated store across both worker fleets. Only the private runtime network can
# reach it. The random credential never appears in the container arguments or deployment logs.
registration_store() {
    store=emhare-registration-valkey
    if state=$(docker inspect --format '{{index .Config.Labels "zw.ac.uz.emhare.registration"}} {{.State.Running}}' "$store" 2>/dev/null); then
        [ "$state" = "$project true" ] || fail "Check registration limit store ownership and health."
    else
        docker run -d --name "$store" --restart unless-stopped --network emhare-college-runtime \
            --label "zw.ac.uz.emhare.registration=$project" --memory 128m \
            --mount type=volume,src=emhare-registration-secret,dst=/credential \
            valkey/valkey:9-alpine sh -ec '
                umask 077
                if [ ! -s /credential/password ]; then
                    head -c 36 /dev/urandom | base64 > /credential/new
                    test "$(wc -c < /credential/new)" -eq 49
                    chown 10001:10001 /credential/new
                    chmod 400 /credential/new
                    mv /credential/new /credential/password
                fi
                printf "requirepass %s\\n" "$(cat /credential/password)" > /data/registration.conf
                chown valkey:valkey /data/registration.conf
                exec docker-entrypoint.sh valkey-server /data/registration.conf --save "" \
                    --appendonly no --maxmemory 64mb --maxmemory-policy noeviction
            ' >/dev/null
    fi
    tries=0
    until docker exec "$store" sh -ec 'VALKEYCLI_AUTH="$(cat /credential/password)" valkey-cli ping' 2>/dev/null | grep -qx PONG; do
        tries=$((tries+1))
        [ "$tries" -lt 15 ] || fail "Registration limit store is unavailable."
        sleep 2
    done
}
warm() {
    service=$1
    name=emhare-handoff-$service
    image=${project}_$service:$revision
    info=$(docker image inspect --format '{{.Id}} {{index .Config.Labels "zw.ac.uz.emhare.service"}} {{index .Config.Labels "org.opencontainers.image.revision"}}' "$image")
    [ "${info#* }" = "$service $revision" ] || fail "Incorrect image for $service."
    if existing=$(owned "$name" 2>/dev/null); then
        [ "$(docker inspect --format '{{index .Config.Labels "com.docker.compose.project"}}' "$name")" = "$project-handoff" ] || fail "Unexpected Compose ownership for $name."
        [ "$existing" = "$project $revision true" ] || fail "Inspect retained $name before retrying."
        return
    fi
    shift
    key_mount=
    registration_mount=
    case "$service" in
        accommodation-service|admissions-service|assessment-results-service|dining-service|documents-reporting-service|exams-timetabling-service|finance-service|student-records-service)
            registration_mount=--mount=type=volume,src=emhare-registration-secret,dst=/run/registration-secret,readonly ;;
    esac
    case "$service" in
        core-identity-service) port=8081; set -- --spring.flyway.locations=classpath:db/migration,classpath:db/events-test ;;
        academic-setup-service) port=8082; set -- --spring.flyway.locations=classpath:db/migration,classpath:db/events-test ;;
        admissions-service) port=8083; set -- --spring.flyway.locations=classpath:db/migration,classpath:db/events-test --emhare.http-service-client.client-credentials.group-names=academic-setup-background,confidential-reference-storage,registry-ownership ;;
        finance-service)
            port=8084
            set -- --spring.profiles.include=ecocash-uat
            initialise_key emhare-college-finance-keys payment.key
            key_mount=--mount=type=volume,src=emhare-college-finance-keys,dst=/run/payment-keys,readonly
            ;;
        student-records-service) port=8085 ;;
        assessment-results-service) port=8086 ;;
        exams-timetabling-service) port=8087 ;;
        accommodation-service) port=8088 ;;
        dining-service) port=8089 ;;
        documents-reporting-service) port=8090 ;;
        notifications-service)
            port=8091
            set -- --emhare.notifications.portal-base=https://events.uz.ac.zw/mhare
            initialise_key emhare-college-notification-keys channel.key
            key_mount=--mount=type=volume,src=emhare-college-notification-keys,dst=/run/notification-keys,readonly
            ;;
        communications-service) port=8092; set -- --spring.flyway.locations=classpath:db/migration,classpath:db/events-test ;;
    esac
    # Override Compose labels baked into the image. Project-based removal must
    # never include the temporary workers, even when the old project is down.
    docker run -d --restart unless-stopped --cpu-shares 256 --name "$name" --label "$owner=$project" \
        --label "com.docker.compose.project=$project-handoff" --label "com.docker.compose.service=$name" \
        --env "JDK_JAVA_OPTIONS=-XX:ActiveProcessorCount=2" \
        --network emhare-college-runtime --env "SERVER_PORT=$port" --env "EMHARE_COLLEGE_HOSTNAME=$name" \
        --mount "type=bind,src=/var/lib/emhare-college/settings/$service.env,dst=/run/emhare/service.env,readonly" \
        ${registration_mount:+"$registration_mount"} ${key_mount:+"$key_mount"} --entrypoint /usr/local/bin/start-college-service "${info%% *}" "$@" \
        "--eureka.instance.instance-id=$name:$revision" "--eureka.instance.hostname=$name" \
        --spring.datasource.hikari.minimum-idle=1 --spring.datasource.hikari.maximum-pool-size=5 >/dev/null
    echo "Started private $service"
}
ready() {
    for worker in $services; do
        instance "$1-$worker" UP >/dev/null || return 1
    done
    public_ready
}
wait_for_fleet() {
    attempt=0
    until members=$(snapshot) && ready "$1"; do
        attempt=$((attempt+1))
        [ "$attempt" -lt 90 ] || fail "Timed out waiting for $1. Retaining serving workers."
        if [ $((attempt%6)) -eq 1 ]; then echo "Waiting for $1 discovery and public API"; fi
        sleep 8
    done
}
drain() {
    leaving=$1
    serving=$2
    # Verify the complete set before changing the first registration.
    for service in $services; do
        identifier=$(instance "$leaving-$service" UP) || fail "Missing or ambiguous $leaving-$service."
        case "$identifier" in "$service":[0-9]*:*|emhare-handoff-"$service":*) ;; *) fail "Unexpected registration for $service." ;; esac
        case "$identifier" in *[!a-zA-Z0-9:._-]*) fail "Invalid instance identifier." ;; esac
    done
    for service in $services; do
        identifier=$(instance "$leaving-$service" UP)
        app=$(echo "$service" | tr '[:lower:]' '[:upper:]')
        registry PUT "apps/$app/$identifier/status?value=OUT_OF_SERVICE" >/dev/null ||
            fail "Cannot drain $service. Both fleets retained."
    done
    confirm_drain
}
confirm_drain() {
    # Registry and gateway caches can still reference old workers during a rolling change.
    round=0
    while :; do
        members=$(snapshot) || fail "Registry unavailable."
        pending=0
        ready "$serving" || pending=1
        for service in $services; do
            instance "$leaving-$service" OUT_OF_SERVICE >/dev/null || pending=1
        done
        [ "$pending" -eq 1 ] || break
        round=$((round+1))
        [ "$round" -lt 18 ] || fail "Registrations did not drain."
        sleep 5
    done
    echo "Draining $leaving for 125 seconds"
    round=0
    while [ "$round" -lt 5 ]; do
        sleep 25
        members=$(snapshot) && ready "$serving" || fail "Check the $serving workers."
        for service in $services; do
            instance "$leaving-$service" OUT_OF_SERVICE >/dev/null || fail "Lost drain for $service."
        done
        round=$((round+1))
    done
}
case "$phase" in
    prepare)
        images=$(build_compose config --no-env-resolution --images)
        revision=$(printf '%s\n' "$images" | head -1 | cut -d: -f2)
        [ "${#revision}" -eq 40 ] || fail "Missing release revision."
        case "$revision" in *[!0-9a-f]*) fail "Invalid release revision." ;; esac
        for service in $services; do
            echo "$images" | grep -Fxq "${project}_$service:$revision" || fail "Missing image $service."
        done
        public_ready || fail "Public API unavailable before build. Keeping the serving fleet."
        build_compose build --build-arg "EMHARE_SOURCE_REVISION=$revision"
        managed_ready
        registration_store
        public_ready || fail "Public API unavailable before handoff."
        members=$(snapshot) || fail "Registry unavailable."
        resume=false
        if instance emhare-managed-academic-setup-service OUT_OF_SERVICE >/dev/null; then
            for service in $services; do
                instance "emhare-managed-$service" OUT_OF_SERVICE >/dev/null ||
                    fail "Partial managed drain. Inspect $service before retrying."
            done
            verify_handoff
            resume=true
            echo "Resuming handoff from verified private workers at $handoff_revision."
        else
            docker exec "$gateway" cat /proc/meminfo | awk '/^MemAvailable:/ {ok=($2 >= 7340032)} END {exit !ok}' ||
                fail "Need at least 7 GiB of available memory to start the private workers."
            for service in $services; do warm "$service"; done
        fi
        managed_ready
        wait_for_fleet emhare-handoff
        for service in $services; do
            docker exec "emhare-handoff-$service" curl -fsS --max-time 6 \
                "http://127.0.0.1:$(docker inspect --format '{{range .Config.Env}}{{println .}}{{end}}' "emhare-handoff-$service" | sed -n 's/^SERVER_PORT=//p')/actuator/health/readiness" |
                grep -q '"UP"' || fail "Readiness failed for $service."
        done
        verify_handoff
        if [ "$resume" = true ]; then
            leaving=emhare-managed
            serving=emhare-handoff
            confirm_drain
        else
            drain emhare-managed emhare-handoff
        fi
        echo "Private workers serving $handoff_revision. Safe for Compose replacement."
        ;;
    finish)
        images=$(docker compose -f "$manifest" --env-file ./.env --project-name "$project" config --images)
        members=$(snapshot) || fail "Registry unavailable."
        verify_handoff
        docker compose -f "$manifest" --env-file ./.env --project-name "$project" up -d --no-build --wait
        managed_ready
        wait_for_fleet emhare-managed
        drain emhare-handoff emhare-managed
        for service in $services; do
            name=emhare-handoff-$service
            docker stop --time 120 "$name" >/dev/null && docker rm "$name" >/dev/null || fail "Check $name."
        done
        echo "College handoff complete."
        ;;
    *) fail "Unknown phase." ;;
esac
