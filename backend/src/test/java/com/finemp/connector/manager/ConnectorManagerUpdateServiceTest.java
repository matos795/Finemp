package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerUpdateServiceTest {
    @TempDir Path directory;

    @Test
    void missingRuntimeRejectsUpdateWithoutElevation() throws Exception {
        var jar = Files.writeString(directory.resolve("connector.jar"), "synthetic");
        var invoker = new FakeInvoker();
        var updater = new FakeUpdater();
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                updater);

        var result = service.updateRuntime(new ConnectorManagerUpdateRequest(jar));

        assertThat(result.success()).isFalse();
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.NOT_INSTALLED);
        assertThat(updater.requests).isEmpty();
        assertThat(invoker.commands).isEmpty();
    }

    @Test
    void missingJarFailsBeforeElevatedUpdater() throws Exception {
        installedRuntime();
        var invoker = new FakeInvoker();
        invoker.enqueue(running());
        var updater = new FakeUpdater();
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                updater);

        var result = service.updateRuntime(new ConnectorManagerUpdateRequest(directory.resolve("missing.jar")));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("JAR local válido");
        assertThat(updater.requests).isEmpty();
    }

    @Test
    void runningRuntimeMustBeRunningAfterSuccessfulUpdate() throws Exception {
        installedRuntime();
        var jar = Files.writeString(directory.resolve("new-connector.jar"), "synthetic");
        var invoker = new FakeInvoker();
        invoker.enqueue(running());
        invoker.enqueue(running());
        var updater = new FakeUpdater();
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                updater);

        var result = service.updateRuntime(new ConnectorManagerUpdateRequest(jar));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("Runtime atualizado e em execução.");
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.RUNNING);
        assertThat(updater.requests).extracting(ConnectorManagerUpdateRequest::connectorJarPath)
                .containsExactly(jar.toAbsolutePath().normalize());
    }

    @Test
    void updaterFailureIsSanitizedAndRefreshesObservedStatus() throws Exception {
        installedRuntime();
        var jar = Files.writeString(directory.resolve("new-connector.jar"), "synthetic");
        var invoker = new FakeInvoker();
        invoker.enqueue(running());
        invoker.enqueue(running());
        var updater = new FakeUpdater();
        updater.result = new ConnectorManagerProcessInvoker.Result(3, "private", "password=private");
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                updater);

        var result = service.updateRuntime(new ConnectorManagerUpdateRequest(jar));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("preservado ou restaurado");
        assertThat(result.toString()).doesNotContain("private", "password");
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.RUNNING);
    }

    private void installedRuntime() throws Exception {
        Files.writeString(directory.resolve("connector-windows-control.ps1"), "# synthetic");
        Files.writeString(directory.resolve("connector-windows-run.ps1"), "# synthetic");
        Files.writeString(directory.resolve("connector-windows-runtime.json"), "{}");
        Files.writeString(directory.resolve("connector-windows-installation.complete"), "version=1");
    }

    private static ConnectorManagerProcessInvoker.Result running() {
        return new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                "");
    }

    private static final class FakeUpdater implements ConnectorManagerUpdater {
        final List<ConnectorManagerUpdateRequest> requests = new ArrayList<>();
        ConnectorManagerProcessInvoker.Result result = new ConnectorManagerProcessInvoker.Result(0, "", "");

        @Override
        public ConnectorManagerProcessInvoker.Result update(ConnectorManagerUpdateRequest request) {
            requests.add(request);
            return result;
        }
    }

    private static final class FakeInvoker implements ConnectorManagerProcessInvoker {
        final List<List<String>> commands = new ArrayList<>();
        final ArrayDeque<Result> results = new ArrayDeque<>();

        void enqueue(Result result) {
            results.addLast(result);
        }

        @Override
        public Result invoke(List<String> command) {
            commands.add(List.copyOf(command));
            return results.isEmpty()
                    ? new Result(1, "", "")
                    : results.removeFirst();
        }
    }
}
