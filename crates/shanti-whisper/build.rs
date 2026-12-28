use std::env;

fn main() {
    println!("cargo:rerun-if-changed=third_party/whisper.cpp");

    let target_family = env::var("CARGO_CFG_TARGET_FAMILY").unwrap_or_default();
    let target_os = env::var("CARGO_CFG_TARGET_OS").unwrap_or_default();

    let mut c_build = cc::Build::new();
    c_build
        .include("third_party/whisper.cpp")
        .std("c11")
        .flag("-O3")
        .define("NDEBUG", None)
        .warnings(false)
        .file("third_party/whisper.cpp/ggml.c")
        .file("third_party/whisper.cpp/ggml-alloc.c")
        .file("third_party/whisper.cpp/ggml-backend.c")
        .file("third_party/whisper.cpp/ggml-quants.c");

    if target_family == "unix" {
        c_build.flag("-pthread");
        c_build.define("_XOPEN_SOURCE", Some("600"));
    }
    if target_os == "linux" {
        c_build.define("_GNU_SOURCE", None);
    }

    c_build.compile("ggml");

    let mut cpp_build = cc::Build::new();
    cpp_build
        .cpp(true)
        .include("third_party/whisper.cpp")
        .std("c++11")
        .flag("-O3")
        .define("NDEBUG", None)
        .warnings(false)
        .file("third_party/whisper.cpp/whisper.cpp");

    if target_family == "unix" {
        cpp_build.flag("-pthread");
        cpp_build.define("_XOPEN_SOURCE", Some("600"));
    }
    if target_os == "linux" {
        cpp_build.define("_GNU_SOURCE", None);
    }
    if target_os == "android" {
        cpp_build.cpp_link_stdlib("c++_static");
    }

    cpp_build.compile("whisper");
}
