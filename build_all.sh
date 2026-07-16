#!/usr/bin/env bash
# Builds one jar per supported Minecraft version and collects them into dist/.
# The target list must match the `targets` table in build.gradle.
set -euo pipefail
cd "$(dirname "$0")"

targets=(1.18.2 1.19.2 1.19.4 1.20.1 1.20.4 1.20.6 1.21.1 1.21.4 1.21.5 1.21.8 1.21.11)

mkdir -p dist

for target in "${targets[@]}"; do
    echo "=== Building for Minecraft $target ==="
    ./gradlew build "-Pmc_target=$target"
    # build/libs accumulates jars across runs; take only the newest for this target.
    jar=$(ls -t build/libs/*"mc$target.jar" | grep -v -- '-sources' | head -1)
    cp "$jar" dist/
done

echo "=== Merging into the single multi-version jar ==="
mod_version=$(grep '^mod_version=' gradle.properties | cut -d= -f2 | tr -d '[:space:]')
min_loader=$(grep '^min_loader_version=' gradle.properties | cut -d= -f2 | tr -d '[:space:]')
merged_version="$mod_version+multi"
merge_dir=build/merged
rm -rf "$merge_dir"
mkdir -p "$merge_dir/META-INF"

# Overlay every per-version jar. Family classes live in disjoint packages; the shared
# classes are identical in each jar, so overwrite order does not matter.
for target in "${targets[@]}"; do
    jar=$(ls -t dist/*"mc$target.jar" | head -1)
    unzip -oq "$jar" -d "$merge_dir" -x fabric.mod.json "META-INF/*"
done

# One manifest for the merged jar. The loom attributes tell tooling the mixin
# annotations are inline-remapped to intermediary (no refmaps).
printf '%s\r\n' \
    "Manifest-Version: 1.0" \
    "Fabric-Jar-Type: classes" \
    "Fabric-Loom-Mixin-Remap-Type: static" \
    "Fabric-Mapping-Namespace: intermediary" \
    "" > "$merge_dir/META-INF/MANIFEST.MF"

# The merged manifest lists every family's mixin config; the mod's mixin plugin
# activates only the one matching the detected game version at runtime.
sed -e "s/\${version}/$merged_version/" -e "s/\${min_loader}/$min_loader/" \
    merged.fabric.mod.json > "$merge_dir/fabric.mod.json"

merged_jar="dist/playertagger-$merged_version.jar"
rm -f "$merged_jar"
(cd "$merge_dir" && jar cfM "../../$merged_jar" .)

echo "Done. Jars collected in dist/:"
ls -1 dist/*.jar
echo
echo "Single multi-version jar: $merged_jar"
