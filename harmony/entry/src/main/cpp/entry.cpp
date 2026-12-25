#include <napi/native_api.h>
#include <string>

extern "C" void androidx_compose_ui_arkui_init(napi_env, napi_value);
using Send = void (*)(const char*, const char*, const char*);
extern "C" napi_value XianqiArkUIViewController(napi_env, Send);
extern "C" void XianqiCatalogEvent(const char*, const char*, const char*);

// One UI environment. Compose dispatches these callbacks on the ArkTS main thread.
static napi_env uiEnv = nullptr;
static napi_ref handler = nullptr;

static void Dispatch(const char* command, const char* key, const char* value) {
    napi_env env = uiEnv;
    if (!env || !handler) return;
    napi_handle_scope scope;
    if (napi_open_handle_scope(env, &scope) != napi_ok) return;
    napi_value fn, receiver, args[3];
    if (napi_get_reference_value(env, handler, &fn) == napi_ok &&
        napi_get_global(env, &receiver) == napi_ok &&
        napi_create_string_utf8(env, command, NAPI_AUTO_LENGTH, &args[0]) == napi_ok &&
        napi_create_string_utf8(env, key, NAPI_AUTO_LENGTH, &args[1]) == napi_ok &&
        napi_create_string_utf8(env, value, NAPI_AUTO_LENGTH, &args[2]) == napi_ok) {
        napi_call_function(env, receiver, fn, 3, args, nullptr);
    }
    napi_close_handle_scope(env, scope);
}

static napi_value CreateController(napi_env env, napi_callback_info info) {
    size_t count = 1;
    napi_value fn;
    napi_valuetype type;
    if (napi_get_cb_info(env, info, &count, &fn, nullptr, nullptr) != napi_ok || count != 1 ||
        napi_typeof(env, fn, &type) != napi_ok || type != napi_function) {
        napi_throw_type_error(env, nullptr, "Missing catalog callback");
        return nullptr;
    }
    if (handler && uiEnv == env) napi_delete_reference(env, handler);
    uiEnv = env;
    handler = nullptr;
    if (napi_create_reference(env, fn, 1, &handler) != napi_ok) return nullptr;
    return XianqiArkUIViewController(env, Dispatch);
}

static napi_value CatalogEvent(napi_env env, napi_callback_info info) {
    size_t count = 3;
    napi_value args[3], result;
    napi_get_undefined(env, &result);
    if (env != uiEnv || napi_get_cb_info(env, info, &count, args, nullptr, nullptr) != napi_ok ||
        count != 3) return result;
    std::string fields[3];
    for (int i = 0; i < 3; ++i) {
        size_t length;
        if (napi_get_value_string_utf8(env, args[i], nullptr, 0, &length) != napi_ok ||
            length > (i == 2 ? 2000000 : 64)) return result;
        fields[i].resize(length + 1);
        if (napi_get_value_string_utf8(env, args[i], &fields[i][0], length + 1, &length) != napi_ok) return result;
    }
    XianqiCatalogEvent(fields[0].c_str(), fields[1].c_str(), fields[2].c_str());
    return result;
}

static napi_value Init(napi_env env, napi_value exports) {
    androidx_compose_ui_arkui_init(env, exports);
    napi_property_descriptor properties[] = {
        {"createController", nullptr, CreateController, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"catalogEvent", nullptr, CatalogEvent, nullptr, nullptr, nullptr, napi_default, nullptr}
    };
    if (napi_define_properties(env, exports, 2, properties) != napi_ok) {
        napi_throw_error(env, nullptr, "Cannot register Compose controller");
        return nullptr;
    }
    return exports;
}

static napi_module module = {1, 0, nullptr, Init, "entry", nullptr, {0}};

extern "C" __attribute__((constructor)) void RegisterXianqi() {
    napi_module_register(&module);
}
