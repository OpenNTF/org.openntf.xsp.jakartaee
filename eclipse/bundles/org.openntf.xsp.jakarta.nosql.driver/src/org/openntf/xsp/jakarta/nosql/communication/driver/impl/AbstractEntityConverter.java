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
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Optional;
import java.util.Vector;

import org.eclipse.jnosql.mapping.metadata.EntityMetadata;

/**
 * Contains methods common among multiple driver implementations when converting
 * entities.
 *
 * @author Jesse Gallagher
 * @since 2.8.0
 */
public abstract class AbstractEntityConverter {

	protected <T extends Annotation> Optional<T> getFieldAnnotation(final EntityMetadata classMapping, final String fieldName, final Class<T> annotation) {
		if(classMapping == null) {
			return Optional.empty();
		}
		return classMapping.fields()
			.stream()
			.filter(field -> fieldName.equalsIgnoreCase(field.name()))
			.findFirst()
			.map(EntityUtil::getNativeField)
			.map(field -> field.getAnnotation(annotation));
	}

	protected Optional<Type> getFieldType(final EntityMetadata classMapping, final String fieldName) {
		if(classMapping == null) {
			return Optional.empty();
		}
		return classMapping.fields()
			.stream()
			.filter(field -> fieldName.equalsIgnoreCase(field.name()))
			.findFirst()
			.map(EntityUtil::getNativeField)
			.map(Field::getGenericType);
	}

	public static Object applyPrecision(final Object dominoVal, final int precision) {
		if(dominoVal instanceof Number n) {
			BigDecimal decimal = BigDecimal.valueOf(n.doubleValue());
			return decimal.setScale(precision, RoundingMode.HALF_UP).doubleValue();
		} else if(dominoVal instanceof Collection c && !c.isEmpty()) {
			Vector<Object> result = new Vector<>(c.size());
			for(Object obj : c) {
				if(obj instanceof Number n) {
					BigDecimal decimal = BigDecimal.valueOf(n.doubleValue());
					result.add(decimal.setScale(precision, RoundingMode.HALF_UP).doubleValue());
				} else {
					result.add(obj);
				}
			}
			return result;
		} else {
			return dominoVal;
		}
	}
}
