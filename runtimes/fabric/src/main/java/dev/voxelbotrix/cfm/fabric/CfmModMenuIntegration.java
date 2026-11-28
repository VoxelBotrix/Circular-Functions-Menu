package dev.voxelbotrix.cfm.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.voxelbotrix.cfm.client.CfmClient;

public final class CfmModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return CfmClient::createSettingsScreen;
    }
}
