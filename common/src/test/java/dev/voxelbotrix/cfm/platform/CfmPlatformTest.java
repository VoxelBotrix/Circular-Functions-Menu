package dev.voxelbotrix.cfm.platform;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class CfmPlatformTest {
    @AfterEach
    void tearDown() {
        CfmPlatform.resetForTesting();
    }

    @Test
    void throwsExplicitIllegalStateWhenNoServiceProviderIsRegistered() {
        CfmPlatform.resetForTesting();
        IllegalStateException exception = assertThrows(IllegalStateException.class, CfmPlatform::services);
        assertTrue(exception.getMessage().contains(PlatformServices.class.getName()));
    }

    @Test
    void returnsInstalledTestingServicesInstance() {
        PlatformServices stub = mock(PlatformServices.class);
        CfmPlatform.installForTesting(stub);
        assertSame(stub, CfmPlatform.services());
    }
}
