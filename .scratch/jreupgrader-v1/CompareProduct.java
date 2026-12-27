import java.nio.file.*;
import java.util.*;
import com.kk.pde2tycho.json.Json;

/**
 * Compares the readiness report with a product that Tycho built. Ticket 16 has the command.
 * Arguments: the file readiness-report.json, and the plugins folder of the product.
 */
class CompareProduct {
	public static void main(String[] args) throws Exception {
		Map<String, Boolean> target = new HashMap<>(); // name_version -> in use
		for (Object o : Json.asList(Json.parseObject(Files.readString(Path.of(args[0]))).get("targetBundles"))) {
			Map<?, ?> bundle = (Map<?, ?>) o;
			target.merge(bundle.get("name") + "_" + bundle.get("version"), (Boolean) bundle.get("inUse"), Boolean::logicalOr);
		}
		List<String> inUse = new ArrayList<>(), notInUse = new ArrayList<>(), others = new ArrayList<>();
		try (var files = Files.list(Path.of(args[1]))) {
			files.map(file -> file.getFileName().toString().replaceFirst("\\.jar$", "")).sorted()
					.forEach(name -> (!target.containsKey(name) ? others : target.get(name) ? inUse : notInUse).add(name));
		}
		System.out.println("In the product and in use: " + inUse.size());
		System.out.println("In the product, but NOT in use in the report: " + notInUse.size() + " " + notInUse);
		System.out.println("In the product, but not a target bundle in the report: " + others.size() + " " + others);
	}
}
