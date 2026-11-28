/* Diagnostic spike only: no application authorization or audio. */
#include <bluetooth/bluetooth.h>
#include <bluetooth/rfcomm.h>
#include <bluetooth/sdp.h>
#include <bluetooth/sdp_lib.h>
#include <gio/gio.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>
#include <sys/socket.h>

static const uint8_t service_uuid[16] = {
    0x9f, 0x6b, 0x53, 0xce, 0x22, 0xbf, 0x4c, 0xf9,
    0x9c, 0x3f, 0x7a, 0x2f, 0xb4, 0xc8, 0x45, 0xe1
};

/* Fail closed: an unavailable system bus or absent/changed bond is denial. */
static bool bonded_on_adapter(GDBusConnection *bus, const char *local,
                              const char *remote) {
    GError *error = NULL;
    GVariant *reply = g_dbus_connection_call_sync(
        bus, "org.bluez", "/", "org.freedesktop.DBus.ObjectManager",
        "GetManagedObjects", NULL, G_VARIANT_TYPE("(a{oa{sa{sv}}})"),
        G_DBUS_CALL_FLAGS_NONE, 3000, NULL, &error);
    if (!reply) {
        g_clear_error(&error);
        return false;
    }
    GVariant *objects = g_variant_get_child_value(reply, 0);
    GVariantIter iter;
    const char *path;
    GVariant *interfaces;
    char *adapter_path = NULL;
    g_variant_iter_init(&iter, objects);
    while (g_variant_iter_next(&iter, "{&o@a{sa{sv}}}", &path, &interfaces)) {
        GVariant *props = g_variant_lookup_value(interfaces, "org.bluez.Adapter1",
                                                 G_VARIANT_TYPE("a{sv}"));
        if (props) {
            const char *addr = NULL;
            gboolean powered = FALSE;
            if (g_variant_lookup(props, "Address", "&s", &addr) &&
                g_variant_lookup(props, "Powered", "b", &powered) &&
                powered && g_ascii_strcasecmp(addr, local) == 0) {
                g_free(adapter_path);
                adapter_path = g_strdup(path);
            }
            g_variant_unref(props);
        }
        g_variant_unref(interfaces);
    }
    bool found = false;
    if (adapter_path) {
        g_variant_iter_init(&iter, objects);
        while (g_variant_iter_next(&iter, "{&o@a{sa{sv}}}", &path, &interfaces)) {
            GVariant *props = g_variant_lookup_value(interfaces, "org.bluez.Device1",
                                                     G_VARIANT_TYPE("a{sv}"));
            if (props) {
                const char *addr = NULL, *adapter = NULL;
                gboolean paired = FALSE, bonded = FALSE;
                /* Bonded may be absent on older BlueZ. Do not silently treat
                 * Trusted as authentication. Report unsupported evidence. */
                if (g_variant_lookup(props, "Address", "&s", &addr) &&
                    g_variant_lookup(props, "Adapter", "&o", &adapter) &&
                    g_variant_lookup(props, "Paired", "b", &paired) &&
                    g_variant_lookup(props, "Bonded", "b", &bonded) &&
                    paired && bonded && g_str_equal(adapter, adapter_path) &&
                    g_ascii_strcasecmp(addr, remote) == 0) {
                    found = true;
                }
                g_variant_unref(props);
            }
            g_variant_unref(interfaces);
        }
    }
    g_free(adapter_path);
    g_variant_unref(objects);
    g_variant_unref(reply);
    return found;
}

/* Use SDP, not a guessed channel or standard Bluetooth audio profile. */
static int resolve_channel(const bdaddr_t *local, const bdaddr_t *remote) {
    sdp_session_t *session = sdp_connect(local, remote, 0);
    if (!session) return -1;
    uuid_t uuid;
    sdp_uuid128_create(&uuid, service_uuid);
    uint32_t range = 0x0000ffff;
    sdp_list_t *search = sdp_list_append(NULL, &uuid);
    sdp_list_t *attrs = sdp_list_append(NULL, &range);
    sdp_list_t *responses = NULL;
    int selected = -1;
    unsigned matches = 0;
    int rc = sdp_service_search_attr_req(session, search, SDP_ATTR_REQ_RANGE,
                                         attrs, &responses);
    if (rc == 0) {
        for (sdp_list_t *item = responses; item; item = item->next) {
            sdp_record_t *record = item->data;
            sdp_list_t *protocols = NULL;
            if (sdp_get_access_protos(record, &protocols) == 0) {
                int channel = sdp_get_proto_port(protocols, RFCOMM_UUID);
                if (channel >= 1 && channel <= 30) {
                    selected = channel;
                    ++matches;
                }
            }
            for (sdp_list_t *p = protocols; p; p = p->next)
                sdp_list_free(p->data, NULL);
            sdp_list_free(protocols, NULL);
        }
    }
    for (sdp_list_t *item = responses; item; item = item->next)
        sdp_record_free(item->data);
    sdp_list_free(responses, NULL);
    sdp_list_free(search, NULL);
    sdp_list_free(attrs, NULL);
    sdp_close(session);
    return matches == 1 ? selected : -1;
}

static bool valid_address(const char *text) {
    if (strlen(text) != 17) return false;
    for (size_t i = 0; i < 17; ++i) {
        if (i % 3 == 2 ? text[i] != ':' : !g_ascii_isxdigit(text[i]))
            return false;
    }
    return true;
}

static int connect_secure(const bdaddr_t *local, const bdaddr_t *remote,
                          int channel) {
    int fd = socket(AF_BLUETOOTH, SOCK_STREAM | SOCK_CLOEXEC, BTPROTO_RFCOMM);
    if (fd < 0) return -1;
    struct bt_security security = { .level = BT_SECURITY_HIGH };
    struct sockaddr_rc src = { .rc_family = AF_BLUETOOTH };
    struct sockaddr_rc dst = {
        .rc_family = AF_BLUETOOTH, .rc_channel = (uint8_t)channel
    };
    bacpy(&src.rc_bdaddr, local);
    bacpy(&dst.rc_bdaddr, remote);
    if (setsockopt(fd, SOL_BLUETOOTH, BT_SECURITY, &security, sizeof(security)) < 0 ||
        bind(fd, (struct sockaddr *)&src, sizeof(src)) < 0 ||
        connect(fd, (struct sockaddr *)&dst, sizeof(dst)) < 0) {
        close(fd);
        return -1;
    }
    memset(&security, 0, sizeof(security));
    socklen_t length = sizeof(security);
    if (getsockopt(fd, SOL_BLUETOOTH, BT_SECURITY, &security, &length) < 0 ||
        length != sizeof(security) || security.level < BT_SECURITY_HIGH) {
        close(fd);
        return -1;
    }
    printf("Kernel BT_SECURITY level=%u key_size=%u (not onboarding proof)\n",
           (unsigned)security.level, (unsigned)security.key_size);
    return fd;
}

int main(int argc, char **argv) {
    if (argc == 2 && strcmp(argv[1], "--self-test") == 0) {
        if (!valid_address("AB:01:23:45:67:89") ||
            valid_address("AB:01:23:45:67:8Z") ||
            valid_address("AB-01-23-45-67-89") ||
            valid_address("AB:01:23:45:67:89:00")) return 1;
        puts("Address validation passed (no hardware exercised).");
        return 0;
    }
    if (argc != 3 || !valid_address(argv[1]) || !valid_address(argv[2])) {
        fputs("Usage: wavelink-rfcomm-probe LOCAL_ADAPTER PHONE_ADDRESS\n", stderr);
        return 2;
    }
    /* Bound the entire diagnostic process, including blocking SDP. */
    alarm(20);
    GDBusConnection *bus = g_bus_get_sync(G_BUS_TYPE_SYSTEM, NULL, NULL);
    if (!bus || !bonded_on_adapter(bus, argv[1], argv[2])) {
        if (bus) g_object_unref(bus);
        fputs("No powered adapter and verified existing BlueZ bond; denied.\n", stderr);
        return 3;
    }
    bdaddr_t local, remote;
    str2ba(argv[1], &local);
    str2ba(argv[2], &remote);
    int channel = resolve_channel(&local, &remote);
    if (channel < 0) {
        g_object_unref(bus);
        fputs("WaveLink SDP service unavailable or ambiguous.\n", stderr);
        return 4;
    }
    int fd = connect_secure(&local, &remote, channel);
    if (fd < 0 || !bonded_on_adapter(bus, argv[1], argv[2])) {
        if (fd >= 0) close(fd);
        g_object_unref(bus);
        fputs("Secure RFCOMM/bond verification failed; no fallback.\n", stderr);
        return 5;
    }
    /* Do not send protocol bytes or imply app authorization. */
    close(fd);
    g_object_unref(bus);
    alarm(0);
    puts("RFCOMM probe connected and closed; app authorization/audio not exercised.");
    return 0;
}
