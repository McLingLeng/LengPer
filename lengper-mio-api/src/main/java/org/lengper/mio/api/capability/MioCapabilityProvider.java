package org.lengper.mio.api.capability;

import java.util.Map;
import java.util.Optional;

/**
 * 能力提供者接口：挂载在自定义方块（BlockEntity）或自定义实体上，按朝向暴露能量/流体/物品等跨插件能力。
 */
@FunctionalInterface
public interface MioCapabilityProvider {

    MioCapabilityProvider NONE = new MioCapabilityProvider() {
        @Override
        public <T> Optional<T> getCapability(
            final MioCapability<T> capability,
            final MioDirection side,
            final Map<String, Object> blockEntityData
        ) {
            return Optional.empty();
        }
    };

    <T> Optional<T> getCapability(
        MioCapability<T> capability,
        MioDirection side,
        Map<String, Object> blockEntityData
    );
}
