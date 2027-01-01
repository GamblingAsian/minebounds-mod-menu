package io.github.mineboundsmenu;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;

/**
 * Checks this mod's own GitHub releases at launch and on /updatemodmenu. A newer jar is downloaded, checked against
 * GitHub's SHA-256 and swapped in after the game closes.
 */
final class AutoUpdater {
	/** A message to show in chat once the player is in a world, or null. */
	static volatile String notice;

	private static final AtomicBoolean BUSY = new AtomicBoolean();
	// The update waiting for the game to close. Guarded by BUSY.
	private static volatile String staged;
	private static volatile Path stagedJar;
	private static volatile Path stagedDownload;
	private static volatile Path stagedTarget;
	private static boolean hooked;

	private AutoUpdater() { }

	/** The check at launch. The player only hears about it if there is an update. */
	static void start() {
		run(false);
	}

	/** /updatemodmenu: always reports what happened. */
	static void checkNow() {
		run(true);
	}

	private static void run(boolean manual) {
		if (!BUSY.compareAndSet(false, true)) {
			if (manual) {
				notice = "Already checking for updates";
			}

			return;
		}

		Thread thread = new Thread(() -> {
			String before = staged;
			String answer;

			try {
				deleteOldHelpers();
				answer = check();
				ModMenuClient.LOGGER.info("Update check: {}", answer);
			} catch (Exception e) {
				ModMenuClient.LOGGER.warn("Update check failed", e);
				answer = "Update check failed. Details are in logs/latest.log";
			}

			if (manual || staged != before) {
				notice = answer;
			}

			BUSY.set(false);
		}, "mineboundsmenu-update");
		thread.setDaemon(true);
		thread.start();
	}

	/** Each update runs from a temporary copy of the jar, which cannot delete itself. */
	private static void deleteOldHelpers() {
		try (var files = Files.newDirectoryStream(Path.of(System.getProperty("java.io.tmpdir")), "mineboundsmenu-swapper*.jar")) {
			for (Path file : files) {
				try {
					Files.deleteIfExists(file);
				} catch (IOException e) {
					// Still in use. The next launch gets it.
				}
			}
		} catch (IOException | DirectoryIteratorException e) {
			ModMenuClient.LOGGER.warn("Could not clean up old update files", e);
		}
	}

	private static String check() throws Exception {
		Properties build = new Properties();

		try (InputStream in = AutoUpdater.class.getResourceAsStream("/mineboundsmenu-build.properties")) {
			if (in != null) {
				build.load(in);
			}
		}

		String repo = build.getProperty("repo", "");

		if (!repo.matches("[\\w.-]+/[\\w.-]+")) {
			return "This jar does not know its GitHub repository, so it cannot update itself";
		}

		ModContainer mod = FabricLoader.getInstance().getModContainer(ModMenuClient.MOD_ID).orElseThrow();
		String current = mod.getMetadata().getVersion().getFriendlyString();
		Path jar = mod.getOrigin().getPaths().get(0).toAbsolutePath();

		if (!Files.isRegularFile(jar) || !jar.getFileName().toString().endsWith(".jar")) {
			return "Cannot find this mod's jar file, so it cannot update itself";
		}

		try (HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
				.connectTimeout(Duration.ofSeconds(10)).build()) {
			HttpResponse<String> response = http.send(
					request("https://api.github.com/repos/" + repo + "/releases/latest"), HttpResponse.BodyHandlers.ofString());

			if (response.statusCode() != 200) {
				return "GitHub answered " + response.statusCode() + ". Try again later";
			}

			JsonObject release = JsonParser.parseString(response.body()).getAsJsonObject();
			String latest = release.get("tag_name").getAsString().replaceFirst("^v", "");

			if (!Versions.isNewer(latest, current)) {
				return "You have the newest version (" + current + ")";
			}

			if (latest.equals(staged)) {
				return "Version " + latest + " is already downloaded. Close Minecraft to install it.";
			}

			String name = "minebounds-mod-menu-" + latest + ".jar";

			for (JsonElement element : release.getAsJsonArray("assets")) {
				JsonObject asset = element.getAsJsonObject();

				if (name.equals(asset.get("name").getAsString()) && asset.has("digest") && !asset.get("digest").isJsonNull()) {
					byte[] bytes = download(http, asset.get("browser_download_url").getAsString(), asset.get("digest").getAsString());
					String missing = missing(bytes);

					if (missing != null) {
						return "Version " + latest + " is out, but it needs " + missing + ". Nothing was changed.";
					}

					stage(bytes, jar, jar.resolveSibling(name), latest);
					return "Version " + latest + " downloaded. Close Minecraft to install it.";
				}
			}

			return "Release " + latest + " has no jar to download yet";
		}
	}

	private static HttpRequest request(String url) {
		return HttpRequest.newBuilder(URI.create(url))
				.header("User-Agent", ModMenuClient.MOD_ID)
				.timeout(Duration.ofSeconds(30))
				.build();
	}

	private static byte[] download(HttpClient http, String url, String digest) throws Exception {
		HttpResponse<byte[]> response = http.send(request(url), HttpResponse.BodyHandlers.ofByteArray());

		if (response.statusCode() != 200) {
			throw new IOException("Download got HTTP " + response.statusCode());
		}

		String actual = "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(response.body()));

		if (!actual.equalsIgnoreCase(digest)) {
			throw new IOException("Download does not match GitHub's checksum");
		}

		return response.body();
	}

	/**
	 * What the new version needs that this game doesn't have, or null. The game would not start with such a version, for
	 * example one for a later Minecraft.
	 */
	private static String missing(byte[] jar) throws Exception {
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
			for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
				if (!entry.getName().equals("fabric.mod.json")) {
					continue;
				}

				JsonObject json = JsonParser.parseString(new String(zip.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();

				for (Map.Entry<String, JsonElement> need : json.getAsJsonObject("depends").entrySet()) {
					VersionPredicate wanted = VersionPredicate.parse(need.getValue().getAsString());
					ModContainer have = FabricLoader.getInstance().getModContainer(need.getKey()).orElse(null);

					if (have == null || !wanted.test(have.getMetadata().getVersion())) {
						return need.getKey() + " " + need.getValue().getAsString();
					}
				}

				return null;
			}
		}

		throw new IOException("The download is not a Fabric mod");
	}

	private static void stage(byte[] bytes, Path jar, Path target, String version) throws IOException {
		// ".update" is not loaded by Fabric, so a half-finished update cannot break the game.
		Path download = target.resolveSibling(target.getFileName() + ".update");
		Files.write(download, bytes);

		// A newer release replaces one downloaded earlier in this session.
		if (stagedDownload != null && !stagedDownload.equals(download)) {
			Files.deleteIfExists(stagedDownload);
		}

		stagedJar = jar;
		stagedDownload = download;
		stagedTarget = target;
		staged = version;

		if (!hooked) {
			hooked = true;
			Runtime.getRuntime().addShutdownHook(new Thread(AutoUpdater::swapAfterExit));
		}
	}

	private static void swapAfterExit() {
		try {
			// The helper runs from a temporary copy so that it holds no file in the mods folder.
			Path helper = Files.createTempFile("mineboundsmenu-swapper", ".jar");
			Files.copy(stagedJar, helper, StandardCopyOption.REPLACE_EXISTING);
			Path bin = Path.of(System.getProperty("java.home"), "bin");
			Path java = Files.exists(bin.resolve("javaw.exe")) ? bin.resolve("javaw.exe") : bin.resolve("java");
			new ProcessBuilder(java.toString(), "-cp", helper.toString(), Swapper.class.getName(),
					Long.toString(ProcessHandle.current().pid()), stagedJar.toString(), stagedDownload.toString(),
					stagedTarget.toString())
					.redirectOutput(ProcessBuilder.Redirect.DISCARD)
					.redirectError(ProcessBuilder.Redirect.DISCARD)
					.start();
		} catch (Exception e) {
			ModMenuClient.LOGGER.warn("Could not start the updater", e);
		}
	}
}
