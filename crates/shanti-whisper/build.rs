use std::env;

fn main() {
    println!("cargo:rerun-if-changed=third_party/whisper.cpp");

    let target = env::var("TARGET").unwrap_or_default();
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

    apply_target_simd_flags(&mut c_build, &target);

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

    apply_target_simd_flags(&mut cpp_build, &target);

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

    if target_os == "android" {
        if let Some(ndk_lib_dir) = android_ndk_sysroot_lib_dir() {
            let src = ndk_lib_dir.join("libc++abi.a");
            let out_dir = std::path::PathBuf::from(env::var("OUT_DIR").expect("OUT_DIR not set"));
            let dst = out_dir.join("libc++abi.a");
            if src.exists() {
                std::fs::copy(&src, &dst).expect("failed to copy libc++abi.a to OUT_DIR");
            } else {
                println!("cargo:rustc-link-search=native={}", ndk_lib_dir.display());
            }
        }
        println!("cargo:rustc-link-lib=static=c++abi");
    }
}

fn android_ndk_sysroot_lib_dir() -> Option<std::path::PathBuf> {
    let ndk_home = env::var_os("ANDROID_NDK_HOME")
        .or_else(|| env::var_os("NDK_HOME"))
        .map(std::path::PathBuf::from)?;
    let target = env::var("TARGET").unwrap_or_default();
    let ndk_triple = match target.as_str() {
        "armv7-linux-androideabi" => "arm-linux-androideabi",
        other if !other.is_empty() => other,
        _ => return None,
    };
    let prebuilt_dir = ndk_home.join("toolchains/llvm/prebuilt");
    let entries = std::fs::read_dir(prebuilt_dir).ok()?;
    for entry in entries.flatten() {
        let candidate = entry.path().join("sysroot/usr/lib").join(ndk_triple);
        if candidate.is_dir() {
            return Some(candidate);
        }
    }
    None
}

fn apply_target_simd_flags(build: &mut cc::Build, target: &str) {
    match target {
        "aarch64-linux-android" => {
            build
                .flag("-march=armv8.2-a+fp16+dotprod")
                .flag("-ffast-math");
        }
        "armv7-linux-androideabi" => {
            build.flag("-mfpu=neon");
        }
        _ => {}
    }
}
