// This mod's own build logic, applied to every target after its build.<toolchain>.gradle.kts. The other build files
// belong to the template and are replaced by a template sync (dev/template.json).

val t = extra["target"] as ModTarget

if (t.loader == "fabric") {
    // Fabric API: networking, data reload listener, HUD element, key mappings. Present at run time through
    // deps.dev_mods (the published jar), so it is only compiled against here.
    repositories {
        maven("https://maven.fabricmc.net/") { name = "Fabric" }
    }
    dependencies {
        "compileOnly"("net.fabricmc.fabric-api:fabric-api:${t.prop("deps.fabric_api")}")
    }
}
