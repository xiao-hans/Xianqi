#include <napi/native_api.h>

extern "C" void androidx_compose_ui_arkui_init(napi_env, napi_value);
extern "C" napi_value XianqiArkUIViewController(napi_env);

static napi_value CreateController(napi_env env, napi_callback_info) {
    return XianqiArkUIViewController(env);
}

static napi_value Init(napi_env env, napi_value exports) {
    androidx_compose_ui_arkui_init(env, exports);
    napi_property_descriptor property = {
        "createController", nullptr, CreateController, nullptr, nullptr, nullptr, napi_default, nullptr
    };
    if (napi_define_properties(env, exports, 1, &property) != napi_ok) {
        napi_throw_error(env, nullptr, "Cannot register Compose controller");
        return nullptr;
    }
    return exports;
}

static napi_module module = {1, 0, nullptr, Init, "entry", nullptr, {0}};

extern "C" __attribute__((constructor)) void RegisterXianqi() {
    napi_module_register(&module);
}
