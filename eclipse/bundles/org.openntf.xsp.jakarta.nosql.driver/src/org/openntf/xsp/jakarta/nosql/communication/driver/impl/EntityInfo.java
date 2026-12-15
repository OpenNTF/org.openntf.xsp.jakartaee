package org.openntf.xsp.jakarta.nosql.communication.driver.impl;

import java.lang.annotation.Annotation;
import java.util.Map;

import org.eclipse.jnosql.mapping.metadata.EntityMetadata;

public record EntityInfo(
	EntityMetadata entityMetadata,
	Map<String, Class<?>> itemTypes,
	Map<String, String> normalizedItemNames,
	Map<String, Map<Class<? extends Annotation>, Annotation>> fieldAnnotations
) { }
