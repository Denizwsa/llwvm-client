package wsa.llwvm.opsec;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.server.packs.resources.IoSupplier;
import wsa.llwvm.hacks.features.player.OpSec;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import java.util.Set;

/** Server pack wrapper that keeps only lang data and strips visual/audio content and owned mod shaders. */
public final class LangOnlyPackResources implements PackResources {
    private final PackResources delegate;

    public LangOnlyPackResources(PackResources delegate) {
        this.delegate = delegate;
    }

    private static boolean filterActive() {
        return OpSec.stripServerPackContent();
    }

    @Override
    public IoSupplier<InputStream> getRootResource(String... paths) {
        return delegate.getRootResource(paths);
    }

    @Override
    public IoSupplier<InputStream> getResource(PackType type, Identifier location) {
        if (filterActive() && !isLangResource(type, location.getPath())) return null;
        if (shouldStripShader(type, location.getPath(), location.getNamespace())) return null;
        return delegate.getResource(type, location);
    }

    @Override
    public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
        if (filterActive() && !isLangPath(type, path)) return;
        if (stripsShaderNamespace(type, namespace)) {
            delegate.listResources(type, namespace, path, (loc, supplier) -> {
                if (!loc.getPath().startsWith("shaders/")) output.accept(loc, supplier);
            });
            return;
        }
        delegate.listResources(type, namespace, path, output);
    }

    @Override
    public Set<String> getNamespaces(PackType type) {
        return delegate.getNamespaces(type);
    }

    @Override
    public <T> T getMetadataSection(MetadataSectionType<T> type) throws IOException {
        return delegate.getMetadataSection(type);
    }

    @Override
    public PackLocationInfo location() {
        return delegate.location();
    }

    @Override
    public String packId() {
        return delegate.packId();
    }

    @Override
    public Optional<KnownPack> knownPackInfo() {
        return delegate.knownPackInfo();
    }

    @Override
    public void close() {
        delegate.close();
    }

    private static boolean isLangResource(PackType type, String path) {
        return type == PackType.CLIENT_RESOURCES && path.startsWith("lang/") && path.endsWith(".json");
    }

    private static boolean isLangPath(PackType type, String path) {
        return type == PackType.CLIENT_RESOURCES && (path.equals("lang") || path.startsWith("lang/"));
    }

    private boolean shouldStripShader(PackType type, String path, String namespace) {
        return path.startsWith("shaders/") && stripsShaderNamespace(type, namespace);
    }

    private boolean stripsShaderNamespace(PackType type, String namespace) {
        return type == PackType.CLIENT_RESOURCES
                && !"minecraft".equals(namespace)
                && OpSec.stripModShaders()
                && !OpSecRegistry.isServerPackShaderAllowed(namespace);
    }
}
