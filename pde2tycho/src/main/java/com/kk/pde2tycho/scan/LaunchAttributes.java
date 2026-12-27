package com.kk.pde2tycho.scan;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.w3c.dom.Element;

import com.kk.pde2tycho.xml.Xml;

/** The attributes of a launch configuration, by their key. {@code lists} also has the sets. */
public record LaunchAttributes(String type, Map<String, String> strings, Map<String, Boolean> booleans,
		Map<String, List<String>> lists) {

	public static final String OSGI_FRAMEWORK = "org.eclipse.pde.ui.EquinoxLauncher";
	public static final String ECLIPSE_APPLICATION = "org.eclipse.pde.ui.RuntimeWorkbench";
	public static final String LAUNCH_GROUP = "org.eclipse.debug.core.groups.GroupLaunchConfigurationType";

	public static LaunchAttributes read(Path file) throws IOException {
		Element root = Xml.parse(file).getDocumentElement();
		LaunchAttributes attributes = new LaunchAttributes(root.getAttribute("type"), new HashMap<>(), new HashMap<>(),
				new HashMap<>());
		for (Element e : Xml.children(root)) {
			String key = e.getAttribute("key");
			switch (e.getTagName()) {
				case "stringAttribute", "intAttribute" -> attributes.strings.put(key, e.getAttribute("value"));
				case "booleanAttribute" -> attributes.booleans.put(key, Boolean.valueOf(e.getAttribute("value")));
				case "setAttribute", "listAttribute" -> {
					List<String> values = new ArrayList<>();
					for (Element entry : Xml.children(e)) {
						values.add(entry.getAttribute("value"));
					}
					attributes.lists.put(key, values);
				}
				default -> {
					// nothing needs the other kinds (mapAttribute)
				}
			}
		}
		return attributes;
	}
}
