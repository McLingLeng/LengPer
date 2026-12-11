package org.lengper.mio.api;

import org.lengper.mio.api.bytecode.MioTransformerRegistry;
import org.lengper.mio.api.meta.MioManifest;
import org.slf4j.Logger;

import java.nio.file.Path;

/**
 * 预引导与引导阶段上下文。
 */
public interface MioBootstrapContext {

    MioEngine engine();

    MioPluginContainer container();

    MioManifest manifest();

    Logger logger();

    Path dataDirectory();

    MioTransformerRegistry transformers();

    default MioNativeDeclarations nativeDeclarations() {
        return MioNativeDeclarations.NONE;
    }
}
