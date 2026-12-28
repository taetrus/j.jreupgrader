import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import com.kk.pde2tycho.json.Json;

/**
 * Compares the readiness report with a product that Tycho built. Ticket 16 has the command.
 * Arguments: the file readiness-report.json, and the plugins folder of the product.
 */
class CompareProduct {
	public static void main(String[] args) throws Exception {
		Map<String, Object> report = Json.parseObject(Files.readString(Path.of(args[0])));
		Map<String, Boolean> target = new HashMap<>(); // name_version -> in use
		for (Object bundle : Json.asList(report.get("targetBundles"))) {
			target.merge(Json.getString(bundle, "name") + "_" + version(Json.getString(bundle, "version")),
					(Boolean) Json.get(bundle, "inUse"), Boolean::logicalOr);
		}
		Set<String> application = new HashSet<>();
		Json.asList(report.get("bundles")).forEach(bundle -> application.add(Json.getString(bundle, "name")));

		List<String> inUse = new ArrayList<>(), notInUse = new ArrayList<>(), own = new ArrayList<>(), others = new ArrayList<>();
		try (var files = Files.list(Path.of(args[1]))) {
			files.map(file -> file.getFileName().toString().replaceFirst("\\.jar$", "")).sorted()
					.forEach(name -> (target.containsKey(name) ? target.get(name) ? inUse : notInUse
							: application.stream().anyMatch(a -> name.startsWith(a + "_")) ? own : others).add(name));
		}
		System.out.println("In the product and in use: " + inUse.size());
		System.out.println("In the product, but NOT in use in the report: " + notInUse.size() + " " + notInUse);
		System.out.println("In the product, and a bundle of the application: " + own.size());
		System.out.println("In the product, but not in the report: " + others.size() + " " + others);
	}

	/** A manifest can have 3.9 or 1.02.3. The file in the product then has 3.9.0 or 1.2.3. */
	private static String version(String text) {
		Matcher parts = Pattern.compile("(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?(\\..+)?").matcher(text);
		return !parts.matches() ? text : number(parts.group(1)) + "." + number(parts.group(2)) + "." + number(parts.group(3))
				+ (parts.group(4) == null ? "" : parts.group(4));
	}

	private static long number(String digits) {
		return digits == null ? 0 : Long.parseLong(digits);
	}
}
