//! Генератор Kotlin-биндингов из собранного cdylib (library mode).

use uniffi_bindgen::bindings::KotlinBindingGenerator;

struct Empty;

impl uniffi_bindgen::BindgenCrateConfigSupplier for Empty {}

fn main() -> anyhow::Result<()> {
    let mut args = std::env::args().skip(1);
    let lib = args.next().expect("usage: uniffi-gen <lib.so> <out-dir>");
    let out = args.next().expect("usage: uniffi-gen <lib.so> <out-dir>");
    let lib_path = camino::Utf8Path::new(&lib);
    let components = uniffi_bindgen::library_mode::find_components(lib_path, &Empty)?;
    eprintln!("components found: {}", components.len());
    for c in &components {
        eprintln!(" - crate: {} namespace: {}", c.ci.crate_name(), c.ci.namespace());
    }
    uniffi::generate_bindings_library_mode(
        lib_path,
        None,
        &KotlinBindingGenerator,
        &Empty,
        None,
        camino::Utf8Path::new(&out),
        false,
    )?;
    Ok(())
}