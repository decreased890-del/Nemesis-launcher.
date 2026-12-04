package git.artdeell.nemesis.modding.modpacks.api.modloader;

import git.artdeell.nemesis.instances.InstanceInstaller;

import java.io.IOException;

public interface LoaderInstaller {
    boolean requiresGuiInstallation();
    InstanceInstaller createInstaller() throws IOException;
    String installHeadlessly() throws IOException;
}
