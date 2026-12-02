fn main() {
    // application icon (resource id 1 is what the window and taskbar use)
    #[cfg(windows)]
    {
        println!("cargo:rerun-if-changed=assets/wetube-stream.rc");
        println!("cargo:rerun-if-changed=assets/wetube-stream.ico");
        println!("cargo:rerun-if-changed=assets/accent");
        let _ = embed_resource::compile("assets/wetube-stream.rc", embed_resource::NONE);
    }
}
