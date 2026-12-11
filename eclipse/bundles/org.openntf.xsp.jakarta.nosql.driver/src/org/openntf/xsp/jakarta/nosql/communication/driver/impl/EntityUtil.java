/*
 * Copyright (c) 2018-2026 Contributors to the XPages Jakarta EE Support Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.openntf.xsp.jakarta.nosql.communication.driver.impl;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.net.URLConnection;
import java.security.AccessController;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivilegedAction;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.TreeMap;

import org.eclipse.jnosql.communication.ValueWriter;
import org.eclipse.jnosql.mapping.metadata.ClassInformationNotFoundException;
import org.eclipse.jnosql.mapping.metadata.EntitiesMetadata;
import org.eclipse.jnosql.mapping.metadata.EntityMetadata;
import org.eclipse.jnosql.mapping.metadata.FieldMetadata;
import org.eclipse.jnosql.mapping.reflection.DefaultFieldMetadata;
import org.openntf.xsp.jakarta.nosql.communication.driver.DominoConstants;
import org.openntf.xsp.jakarta.nosql.mapping.extension.DocumentConfig;

import jakarta.activation.MimetypesFileTypeMap;
import jakarta.enterprise.inject.spi.CDI;
import jakarta.nosql.Column;

/**
 * Contains utility methods for working with NoSQL entities.
 *
 * @author Jesse Gallagher
 * @since 2.9.0
 */
@SuppressWarnings({ "removal", "deprecation", "unchecked" })
public enum EntityUtil {
	;
	
	private static final ThreadLocal<MessageDigest> MD5 = ThreadLocal.withInitial(() -> {
		try {
			return MessageDigest.getInstance("MD5"); //$NON-NLS-1$
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("Unable to load MD5 provider", e);
		}
	});
	
	private static final MimetypesFileTypeMap MIME_TYPES_MAP = new MimetypesFileTypeMap();

	// For now, assume that all implementations used AbstractFieldMetadata
	private static final Field fieldField;
	
	private static final Method osgiLookupMethod;
	private static final List<ValueWriter<Object, Object>> NON_OSGI_WRITERS;
	
	static {
		fieldField = AccessController.doPrivileged((PrivilegedAction<Field>)() -> {
			try {
				Field result = DefaultFieldMetadata.class.getSuperclass().getDeclaredField("field"); //$NON-NLS-1$
				result.setAccessible(true);
				return result;
			} catch (NoSuchFieldException | SecurityException e) {
				throw new RuntimeException(e);
			}
		});
		
		osgiLookupMethod = AccessController.doPrivileged((PrivilegedAction<Method>)() -> {
			try {
				try {
					Class<?> osgiServiceLoader = Class.forName("org.glassfish.hk2.osgiresourcelocator.ServiceLoader", true, EntityUtil.class.getClassLoader()); //$NON-NLS-1$
					return osgiServiceLoader.getMethod("lookupProviderInstances", Class.class); //$NON-NLS-1$
				} catch(ClassNotFoundException e) {
					return null;
				}
			} catch(Exception e) {
				throw new RuntimeException(e);
			}
		});
		
		if(osgiLookupMethod == null) {
			// Use the usual ServiceLoader
			NON_OSGI_WRITERS = ServiceLoader.load(ValueWriter.class).stream()
				.map(ServiceLoader.Provider::get)
				.map(vw -> (ValueWriter<Object, Object>)vw)
				.toList();
		} else {
			NON_OSGI_WRITERS = null;
		}
	}

	public static EntityMetadata getClassMapping(final String entityName) {
		EntitiesMetadata mappings = CDI.current().select(EntitiesMetadata.class).get();
		try {
			return mappings.findByName(entityName);
		} catch(ClassInformationNotFoundException e) {
			// Shouldn't happen, but we should account for it
			return null;
		}
	}
	
	public static EntityInfo getEntityInfo(final String entityName) {
		var metadata = getClassMapping(entityName);
		var itemTypes = getItemTypes(metadata);
		var normalizedItemNames = getNormalizedItemNames(metadata);
		var fieldAnnotations = getFieldAnnotations(metadata);
		return new EntityInfo(metadata, itemTypes, normalizedItemNames, fieldAnnotations);
	}

	private static Map<String, Class<?>> getItemTypes(final EntityMetadata classMapping) {
		if(classMapping != null) {
			var result = new TreeMap<String, Class<?>>(String.CASE_INSENSITIVE_ORDER);
			for(var field : classMapping.fields()) {
				result.put(field.name(), getNativeField(field).getType());
			}
			return result;
		} else {
			return Collections.emptyMap();
		}
	}
	
	private static Map<String, String> getNormalizedItemNames(final EntityMetadata classMapping) {
		if(classMapping != null) {
			Map<String, String> result = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
			for(String name : classMapping.fieldsName()) {
				if(!DominoConstants.FIELD_ID.equals(name)) {
					result.put(name, name);
				}
			}
			return result;
		} else {
			return Collections.emptyMap();
		}
	}

	/**
	 * Determines the back-end item name for the given Java property.
	 *
	 * @param propName the Java property to check
	 * @param mapping the {@link ClassMapping} instance for the class in question
	 * @return the effective item name based on the class properties
	 */
	public static String findItemName(final String propName, final EntityMetadata mapping) {
		if(mapping != null) {
			Column annotation = mapping.fieldMapping(propName)
				.map(EntityUtil::getNativeField)
				.map(f -> f.getAnnotation(Column.class))
				.orElse(null);
			if(annotation != null && !annotation.value().isEmpty()) {
				return annotation.value();
			} else {
				return propName;
			}
		} else {
			return propName;
		}
	}

	public static Field getNativeField(final FieldMetadata fieldMapping) {
		try {
			return (Field)fieldField.get(fieldMapping);
		} catch (IllegalArgumentException | IllegalAccessException e) {
			throw new RuntimeException(e);
		}
	}

	public static String getFormName(final EntityMetadata classMapping) {
		DocumentConfig ann = classMapping.type().getAnnotation(DocumentConfig.class);
		if(ann != null) {
			return ann.formName();
		} else {
			return classMapping.name();
		}
	}
	
	
	public static List<ValueWriter<Object, Object>> getValueWriters() {
		if(osgiLookupMethod == null) {
			return NON_OSGI_WRITERS;
		} else {
			try {
				return (List<ValueWriter<Object, Object>>)osgiLookupMethod.invoke(null, ValueWriter.class);
			} catch (IllegalAccessException | InvocationTargetException e) {
				throw new RuntimeException(e);
			}
		}
	}
	
	public static String composeEtag(final String universalId, final long modTime) {
		BigInteger etag = new BigInteger(universalId, 16);
		BigInteger mod = BigInteger.valueOf(modTime);
		etag = etag.xor(mod);
		etag = etag.xor(mod.shiftLeft(64));
		String val = etag.toString(16);
		int len = val.length();
		if(len < 32) {
			return "0".repeat(32-len) + val; //$NON-NLS-1$
		} else {
			return val;
		}
	}

	public static String md5(final String value) {
		MessageDigest md = MD5.get();
		md.update(String.valueOf(value).getBytes());
		byte[] digest = md.digest();
		StringBuilder sb = new StringBuilder(digest.length * 2);
		for (byte b : digest) {
			String hex = Integer.toHexString(b & 0xFF);
			if(hex.length() == 1) {
				sb.append('0');
			}
			sb.append(hex);
		}
		return sb.toString();
	}
	
	public static String guessContentType(final String fileName) {
		String contentType = URLConnection.guessContentTypeFromName(fileName);
		if(contentType != null && !contentType.isEmpty()) {
			return contentType;
		}

	    contentType = MIME_TYPES_MAP.getContentType(fileName);
		if(contentType != null && !contentType.isEmpty()) {
			return contentType;
		}

		return "application/octet-stream"; //$NON-NLS-1$
	}
	
	public static boolean needsCountData(final EntityMetadata classMapping, boolean processSpecialText) {
		if(!processSpecialText && classMapping != null) {
			boolean requestsCounts = classMapping.fields()
				.stream()
				.map(EntityUtil::getNativeField)
				.map(f -> f.getAnnotation(Column.class))
				.filter(Objects::nonNull)
				.map(Column::value)
				.anyMatch(name ->
					DominoConstants.FIELD_CHILDCOUNT.equals(name)
					|| DominoConstants.FIELD_SIBLINGCOUNT.equals(name)
					|| DominoConstants.FIELD_DESCENDANTCOUNT.equals(name)
				);
			if(!requestsCounts) {
				return false;
			}
		}
		return true;
	}

	private static Map<String, Map<Class<? extends Annotation>, Annotation>> getFieldAnnotations(final EntityMetadata classMapping) {
		var result = new TreeMap<String, Map<Class<? extends Annotation>, Annotation>>(String.CASE_INSENSITIVE_ORDER);
		for(var field : classMapping.fields()) {
			var nativeField = getNativeField(field);
			var annotations = nativeField.getAnnotations();
			var annotationMap = new IdentityHashMap<Class<? extends Annotation>, Annotation>();
			for(var annotation : annotations) {
				annotationMap.put(annotation.annotationType(), annotation);
			}
			result.put(field.name(), annotationMap);
		}
		return result;
	}

	public static <T extends Annotation> Optional<T> getFieldAnnotation(final EntityInfo entityInfo, final String fieldName, final Class<T> annotation) {
		var fieldAnnotations = entityInfo.fieldAnnotations().get(fieldName);
		if(fieldAnnotations != null) {
			return Optional.ofNullable((T)fieldAnnotations.get(annotation));
		} else {
			return Optional.empty();
		}
	}
}
