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
package org.openntf.xsp.jakarta.nosql.communication.driver.lsxbe.util;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.AccessController;
import java.security.PrivilegedAction;
import java.text.MessageFormat;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.Temporal;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Vector;
import java.util.zip.GZIPInputStream;

import org.openntf.xsp.jakarta.nosql.mapping.extension.BooleanStorage;

import lotus.domino.Base;
import lotus.domino.Database;
import lotus.domino.DateRange;
import lotus.domino.DateTime;
import lotus.domino.NotesException;
import lotus.domino.Session;
import lotus.domino.ViewEntry;

/**
 * Contains utility methods for working with files
 *
 * @author Jesse Gallagher
 * @since 2.7.0
 */
public enum DominoNoSQLUtil {
	;

	/**
	 * Optional setting for a directory to be returned by {@link #getTempDirectory()} instead
	 * of the system default.
	 * @since 3.1.0
	 */
	private static Path OVERRIDE_TEMP_DIR;

	/**
	 * Optional setting for a directory to be returned by {@link #getTQrpDirectory()} instead
	 * of the system default.
	 * @since 3.1.0
	 */
	private static Path OVERRIDE_QRP_DIR;
	
	/**
	 * The character used to indicate the start of a special-text block
	 */
	public static final char SPECIAL_TEXT_START = (char) 127;
	/**
	 * The character used to indicate the end of a special-text block
	 */
	public static final char SPECIAL_TEXT_END = (char) 160;

	private static final int ASCII_START = 48;

	private static final String[] SMALL_INTEGERS = new String[100];
	private static final ThreadLocal<int[][]> ONE_CHOICE = ThreadLocal.withInitial(() -> {
		int[][] result = new int[1][];
		result[0] = new int[2];
		return result;
	});
	private static final ThreadLocal<int[][]> TWO_CHOICES = ThreadLocal.withInitial(() -> {
		int[][] result = new int[2][];
		result[0] = new int[2];
		result[1] = new int[2];
		return result;
	});
	private static final ThreadLocal<int[][]> THREE_CHOICES = ThreadLocal.withInitial(() -> {
		int[][] result = new int[3][];
		result[0] = new int[2];
		result[1] = new int[2];
		result[2] = new int[2];
		return result;
	});
	static {
		for (int i = 0; i < SMALL_INTEGERS.length; i++) {
			SMALL_INTEGERS[i] = Integer.toString(i);
		}
	}

	/**
	 * Returns an appropriate temp directory for the system. On Windows, this is
	 * equivalent to <code>System.getProperty("java.io.tmpdir")</code>. On
	 * Linux, however, since this seems to return the data directory in some
	 * cases, it uses <code>/tmp</code>.
	 *
	 * @return an appropriate temp directory for the system
	 */
	public static Path getTempDirectory() {
		Path override = OVERRIDE_TEMP_DIR;
		if(override != null) {
			return override;
		}

		String osName = AccessController.doPrivileged((PrivilegedAction<String>)() -> System.getProperty("os.name")); //$NON-NLS-1$
		if (osName.startsWith("Linux") || osName.startsWith("LINUX")) { //$NON-NLS-1$ //$NON-NLS-2$
			return Paths.get("/tmp"); //$NON-NLS-1$
		} else {
			String tempDir = AccessController.doPrivileged((PrivilegedAction<String>)() -> System.getProperty("java.io.tmpdir")); //$NON-NLS-1$
			return Paths.get(tempDir);
		}
	}

	public static Object toDominoFriendly(final Session session, final Object value, final Optional<BooleanStorage> optBoolean) throws NotesException {
		if(value instanceof Iterable it) {
			Vector<Object> result = new Vector<>();
			for(Object val : it) {
				result.add(toDominoFriendly(session, val, optBoolean));
			}
			return result;
		} else if(value instanceof Date d) {
			return session.createDateTime(d);
		} else if(value instanceof Calendar c) {
			return session.createDateTime(c);
		} else if(value instanceof Number n) {
			return n.doubleValue();
		} else if(value instanceof Boolean b) {
			if(optBoolean.isPresent()) {
				return switch (optBoolean.get().type()) {
					case DOUBLE -> b ? optBoolean.get().doubleTrue() : optBoolean.get().doubleFalse();
					case STRING -> b ? optBoolean.get().stringTrue() : optBoolean.get().stringFalse();
					default -> b ? optBoolean.get().stringTrue() : optBoolean.get().stringFalse();
				};
			}
			return (Boolean)value ? "Y": "N"; //$NON-NLS-1$ //$NON-NLS-2$
		} else if(value instanceof LocalDate d) {
			// TODO fix these Temporals when the API improves
			Instant inst = ZonedDateTime.of(d, LocalTime.of(12, 0), ZoneId.systemDefault()).toInstant();
			DateTime dt = session.createDateTime(Date.from(inst));
			dt.setAnyTime();
			return dt;
		} else if(value instanceof LocalTime t) {
			Instant inst = ZonedDateTime.of(LocalDate.now(), t, ZoneId.systemDefault()).toInstant();
			DateTime dt = session.createDateTime(Date.from(inst));
			dt.setAnyDate();
			return dt;
		} else if(value instanceof LocalDateTime ldt) {
			Instant inst = ZonedDateTime.of(ldt, ZoneId.systemDefault()).toInstant();
			return session.createDateTime(Date.from(inst));
		} else if(value instanceof TemporalAccessor t) {
			Instant inst = Instant.from(t);
			return session.createDateTime(Date.from(inst));
		} else if(value == null) {
			return null;
		} else {
			// TODO support other types above
			return value.toString();
		}
	}

	private static final String ITEM_TEMPTIME = "$$TempTime"; //$NON-NLS-1$
	@SuppressWarnings("nls")
	private static final String FORMULA_TOISODATE = """
		m := @Month($$TempTime);
		d := @Day($$TempTime);
		@Text(@Year($$TempTime)) + "-" + @If(m < 10; "0"; "") + @Text(m) + "-" + @If(d < 10; "0"; "") + @Text(d)""";
	@SuppressWarnings("nls")
	private static final String FORMULA_TOISOTIME = """
		h := @Hour($$TempTime);
		m := @Minute($$TempTime);
		s := @Second($$TempTime);
		@If(h < 10; "0"; "") + @Text(h) + ":" + @If(m < 10; "0"; "") + @Text(m) + ":" + @If(s < 10; "0"; "") + @Text(s)""";

	/**
	 * Converts the provided value read from Domino to a stock JDK type, if necessary.
	 *
	 * @param value the value to convert
	 * @return a stock-JDK object representing the value
	 */
	public static Object toJavaFriendly(final lotus.domino.Database context, final Object value, final Optional<BooleanStorage> optBoolean) {
		if(value instanceof Collection c) {
			List<Object> result = new ArrayList<>(c.size());
			for(Object o : c) {
				result.add(toJavaFriendly(context, o, optBoolean));
			}
			return result;
		} else if(value instanceof Iterable i) {
			List<Object> result = new ArrayList<>();
			for(Object o : i) {
				result.add(toJavaFriendly(context, o, optBoolean));
			}
			return result;
		} else if(value instanceof DateTime dt) {
			try {
				return toTemporal(context, dt);
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
		} else if(value instanceof DateRange dr) {
			try {
				Temporal start = (Temporal)DominoNoSQLUtil.toDominoFriendly(context.getParent(), dr.getStartDateTime(), optBoolean);
				Temporal end = (Temporal)DominoNoSQLUtil.toDominoFriendly(context.getParent(), dr.getEndDateTime(), optBoolean);
				return List.of(start, end);
			} catch (NotesException e) {
				throw new UncheckedNotesException(e);
			}
		} else if(value instanceof Number n) {
			if(optBoolean.isPresent()) {
				if(optBoolean.get().type() == BooleanStorage.Type.DOUBLE) {
					return n.doubleValue() == optBoolean.get().doubleTrue();
				} else {
					return false;
				}
			} else {
				return value;
			}
		} else {
			// String
			if(optBoolean.isPresent()) {
				if(optBoolean.get().type() == BooleanStorage.Type.STRING) {
					return optBoolean.get().stringTrue().equals(value);
				} else {
					return false;
				}
			} else {
				return value;
			}
		}
	}

	public static Temporal toTemporal(final Database context, final DateTime dt) throws NotesException {
		if("lotus.domino.local.DateTime".equals(dt.getClass().getName())) { //$NON-NLS-1$
			return toTemporalLocal(dt);
		} else {
			try {
				String datePart = dt.getDateOnly();
				String timePart = dt.getTimeOnly();
				if(datePart == null || datePart.isEmpty()) {
					lotus.domino.Document tempDoc = context.createDocument();
					try {
						tempDoc.replaceItemValue(ITEM_TEMPTIME, dt).recycle();
						String iso = (String)dt.getParent().evaluate(FORMULA_TOISOTIME, tempDoc).get(0);
						Instant inst = dt.toJavaDate().toInstant();
						int nano = inst.getNano();
						iso += "." + nano; //$NON-NLS-1$
						return LocalTime.from(DateTimeFormatter.ISO_LOCAL_TIME.parse(iso));
					} finally {
						recycle(tempDoc);
					}
				} else if(timePart == null || timePart.isEmpty()) {
					lotus.domino.Document tempDoc = context.createDocument();
					try {
						tempDoc.replaceItemValue(ITEM_TEMPTIME, dt).recycle();
						String iso = (String)dt.getParent().evaluate(FORMULA_TOISODATE, tempDoc).get(0);
						return LocalDate.from(DateTimeFormatter.ISO_LOCAL_DATE.parse(iso));
					} finally {
						recycle(tempDoc);
					}
				} else {
					return dt.toJavaDate().toInstant();
				}
			} finally {
				dt.recycle();
			}
		}
	}
	
	private static Field INNARDS0 = null;
	private static Field INNARDS1 = null;
	
	public static Temporal toTemporalLocal(final DateTime dt) throws NotesException {
		boolean dstActive = dt.isDST();
		// Recycling a lotus.domino.local.DateTime has the interesting side effect that
		//   it writes the innards to instance properties of the object
		dt.recycle();
		try {
			Class<?> dateTimeClass = dt.getClass();
			synchronized(dateTimeClass) {
				if(INNARDS0 == null) {
					INNARDS0 = dateTimeClass.getDeclaredField("mInnards0"); //$NON-NLS-1$
					INNARDS0.setAccessible(true);
					INNARDS1 = dateTimeClass.getDeclaredField("mInnards1"); //$NON-NLS-1$
					INNARDS1.setAccessible(true);
				}
			}
			int innards0 = INNARDS0.getInt(dt);
			int innards1 = INNARDS1.getInt(dt);
			
			return InnardsConverter.decodeInnards(new int[] { innards0, innards1 }, dstActive);
		} catch(Exception e) {
			throw new RuntimeException(e);
		}
	}

	public static DateTime fromTemporal(final Session session, final TemporalAccessor time) throws NotesException {
		try {
			Instant inst = Instant.from(time);
			return session.createDateTime(Date.from(inst));
		} catch(DateTimeException e) {
		}
		try {
			OffsetDateTime dt = OffsetDateTime.from(time);
			return session.createDateTime(Date.from(dt.toInstant()));
		} catch(DateTimeException e) {
		}
		try {
			ZonedDateTime dt = ZonedDateTime.from(time);
			return session.createDateTime(Date.from(dt.toInstant()));
		} catch(DateTimeException e) {
		}
		
		// Special handling for LocalDateTime, as LocalDate and LocalTime lossily convert from them
		if(time instanceof LocalDateTime ldt) {
			Instant inst = ZonedDateTime.of(ldt, ZoneId.systemDefault()).toInstant();
			return session.createDateTime(Date.from(inst));
		}
		
		try {
			LocalDate localDate = LocalDate.from(time);
			Date date = Date.from(ZonedDateTime.of(localDate, LocalTime.now(), ZoneId.systemDefault()).toInstant());
			DateTime dt = session.createDateTime(date);
			dt.setAnyTime();
			return dt;
		} catch(DateTimeException e) {
		}
		try {
			LocalTime localTime = LocalTime.from(time);
			Date date = Date.from(ZonedDateTime.of(LocalDate.now(), localTime, ZoneId.systemDefault()).toInstant());
			DateTime dt = session.createDateTime(date);
			dt.setAnyDate();
			return dt;
		} catch(DateTimeException e) {
		}
		throw new IllegalArgumentException(MessageFormat.format("Unsupported time: {0} (class {1})", time, time == null ? null : time.getClass().getName()));
	}

	public static InputStream wrapInputStream(final InputStream is, final String encoding) throws IOException {
		if("gzip".equals(encoding)) { //$NON-NLS-1$
			return new GZIPInputStream(is);
		} else if(encoding == null || encoding.isEmpty()) {
			return is;
		} else {
			throw new UnsupportedOperationException("Unsupported MIMEBean encoding: " + encoding);
		}
	}

	public static boolean isValid(final lotus.domino.Document doc) {
		try {
			return doc != null && doc.isValid() && !doc.isDeleted() && doc.getCreated() != null;
		} catch (NotesException e) {
			return false;
		}
	}

	/**
	 * Sets the directory to be used for temp files, instead of the system default.
	 *
	 * <p>This path must be on the primary local filesystem.</p>
	 *
	 * @param dir a local-filesystem path to use, or {@code null} to un-set an
	 *        existing value
	 * @since 3.1.0
	 */
	public static void setTempDirectory(final Path dir) {
		OVERRIDE_TEMP_DIR = dir;
	}

	/**
	 * Sets the directory to be used for QRP databases, instead of the system default.
	 *
	 * <p>This path must be on the primary local filesystem.</p>
	 *
	 * @param dir a local-filesystem path to use, or {@code null} to un-set an
	 *        existing value
	 * @since 3.1.0
	 */
	public static void setQrpDirectory(final Path dir) {
		OVERRIDE_QRP_DIR = dir;
	}

	/**
	 * Retrieves the base directory to be used for QRP databases
	 *
	 * @return a path to use for QRP databases, or an empty Optional if this
	 *         was not set
	 * @since 3.1.0
	 */
	public static Optional<Path> getQrpDirectory() {
		return Optional.ofNullable(OVERRIDE_QRP_DIR);
	}

	/**
	 * Recycles any of the provided objects that are {@code lotus.domino}
	 * instances, ignoring any {@code NotesException}s that occur during recycling.
	 * 
	 * @param objects the objects to recycle as necessary
	 * @since 3.8.0
	 */
	public static void recycle(final Object... objects) {
		for(Object obj : objects) {
			if(obj instanceof Base b) {
				try {
					b.recycle();
				} catch (NotesException e) {
					// Ignore, since we can't do anything about that
				}
			} else if(obj instanceof Iterable<?> iterable) {
				iterable.forEach(DominoNoSQLUtil::recycle);
			}
		}
	}
	
	public static Object specialTextDecode(final Object columnValue, final ViewEntry viewEntry) throws NotesException {
		if (!(columnValue instanceof String)) {
			return columnValue;
		}

		final String columnVal = (String) columnValue;

		// First, find the start and end of the special text
		int start_pos = columnVal.indexOf(SPECIAL_TEXT_START);
		if (start_pos < 0) {
			// No special text
			return columnValue;
		}
		int toIndex = columnVal.indexOf(SPECIAL_TEXT_END, start_pos);
		if (toIndex < 0) {
			// No special text
			return columnValue;
		}

		StringBuilder result = new StringBuilder(columnVal.length());

		result.append(columnVal, 0, start_pos);

		String position = null;
		while (start_pos > -1 && toIndex > start_pos) {
			int[][] choices;
			int parameterCount;

			int fromIndex = start_pos + 1;
			switch (columnVal.charAt(fromIndex)) {
				case 'C':
					// @DocChildren
					parameterCount = columnVal.charAt(fromIndex + 1) - ASCII_START;
					final int childCount = viewEntry.getChildCount();
					switch (parameterCount) {
						case 0:
							result.append(toString(childCount));
							break;
						case 1:
							int eqIndex = indexOf(columnVal, '=', fromIndex, toIndex);
							appendReplacing(columnVal, eqIndex + 1, toIndex, '%', toString(childCount),
									result);
							break;
						case 2:
							choices = parseChoices(columnVal, fromIndex + 1);

							if (childCount == 0) {
								interpolateChoice(columnVal, choices[0], 0, result);
							} else {
								interpolateChoice(columnVal, choices[1], childCount, result);
							}

							break;
						case 3:
							choices = parseChoices(columnVal, fromIndex + 1);

							if (childCount == 0) {
								interpolateChoice(columnVal, choices[0], 0, result);
							} else if (childCount == 1) {
								interpolateChoice(columnVal, choices[1], 1, result);
							} else {
								interpolateChoice(columnVal, choices[2], childCount, result);
							}

							break;
					}
					break;
				case 'D':
					// @DocDescendants
					parameterCount = columnVal.charAt(fromIndex + 1) - ASCII_START;
					final int descendantCount = viewEntry.getDescendantCount();
					switch (parameterCount) {
						case 0:
							result.append(toString(descendantCount));
							break;
						case 1:
							int eqIndex = indexOf(columnVal, '=', fromIndex, toIndex);
							appendReplacing(columnVal, eqIndex + 1, toIndex, '%',
									toString(descendantCount),
									result);
							break;
						case 2: {
							// Format: D2;0=opt 1;1=opt 2
							choices = parseChoices(columnVal, fromIndex + 1);

							if (descendantCount == 0) {
								interpolateChoice(columnVal, choices[0], descendantCount, result);
							} else {
								interpolateChoice(columnVal, choices[1], descendantCount, result);
							}

							break;
						}
						case 3: {
							// Format: D2;0=opt 1;1=opt 2;2=opt 3
							choices = parseChoices(columnVal, fromIndex + 1);

							if (descendantCount == 0) {
								interpolateChoice(columnVal, choices[0], descendantCount, result);
							} else if (descendantCount == 1) {
								interpolateChoice(columnVal, choices[1], descendantCount, result);
							} else {
								interpolateChoice(columnVal, choices[2], descendantCount, result);
							}

							break;
						}
					}
					break;
				case 'H':
					// @DocLevel
					result.append(toString(viewEntry.getIndentLevel() + 1));
					break;
				case 'A': {
					// @DocNumber
					/*
					 * Three forms:
					 * 
					 * @DocNumber - all levels separated by "."
					 * 
					 * @DocNumber("") - only the least significant level
					 * 
					 * @DocNumber(char) - all levels separated by char. Note: the formula accepts a
					 * multi-character string, but
					 * displays it as just the string, not the doc level
					 */
					parameterCount = columnVal.charAt(fromIndex + 1) - ASCII_START;
					position = position != null ? position : viewEntry.getPosition('.');
					switch (parameterCount) {
						case 0:
							result.append(position);
							break;
						case 1:
							int eqIndex = indexOf(columnVal, '=', fromIndex, toIndex);
							switch (toIndex - eqIndex - 1) {
								case 0:
									int lastDot = position.lastIndexOf('.');
									if (lastDot > -1) {
										result.append(position, lastDot+1, position.length());
									} else {
										result.append(position);
									}
									break;
								case 1:
									char delim = columnVal.charAt(eqIndex + 1);
									if (delim == '.') {
										result.append(position);
									} else {
										result.append(position.replace('.', delim));
									}
									break;
								default:
									// Mimic formula's weird behavior for multi-character strings
									result.append(columnVal, eqIndex + 1, toIndex);
									break;
							}
							break;
					}
					break;
				}
				case 'J': {
					// @DocParentNumber
					// Same as above, just for the parent, so do the same thing and chomp off the
					// last bit
					if (viewEntry.getIndentLevel() == 0) {
						// Blank
					} else {
						position = position != null ? position : viewEntry.getPosition('.');
						parameterCount = columnVal.charAt(fromIndex + 1) - ASCII_START;
						switch (parameterCount) {
							case 0: {
								int lastDot = position.lastIndexOf('.');
								if (lastDot > -1) {
									result.append(position, 0, lastDot);
								}
								break;
							}
							case 1:
								int eqIndex = indexOf(columnVal, '=', fromIndex, toIndex);
								switch (toIndex - eqIndex - 1) {
									case 0: {
										int lastDot = position.lastIndexOf('.');
										if (lastDot > -1) {
											int prevDot = position.lastIndexOf('.', lastDot - 1);
											if (prevDot > -1) {
												result.append(position, prevDot + 1, lastDot);
											} else {
												result.append(position, 0, lastDot);
											}
										}
										break;
									}
									case 1: {
										int lastDot = position.lastIndexOf('.');
										if (lastDot > -1) {
											String parentPos = position.substring(0, lastDot);
											char delim = columnVal.charAt(eqIndex + 1);
											if (delim == '.') {
												result.append(parentPos);
											} else {
												result.append(parentPos.replace('.', delim));
											}
										}
										break;
									}
									default:
										// Mimic formula's weird behavior for multi-character strings
										result.append(columnVal, eqIndex + 1, toIndex);
										break;
								}
								break;
						}
					}
					break;
				}
				case 'B':
					// @DocSiblings
					result.append(toString(viewEntry.getSiblingCount()));
					break;
				case 'I':
					// @IsCategory
					/*
					 * Three forms:
					 * 
					 * @IsCategory - "*" if it's a category, "" otherwise
					 * 
					 * @IsCategory(string) - string if it's a category, "" otherwise
					 * 
					 * @IsCategory(string1, string 2) - string1 if it's a category, string2
					 * otherwise
					 */
					parameterCount = columnVal.charAt(fromIndex + 1) - ASCII_START;
					switch (parameterCount) {
						case 0:
							if (viewEntry.isCategory()) {
								result.append('*');
							}
							break;
						case 1:
							if (viewEntry.isCategory()) {
								int eqIndex = indexOf(columnVal, '=', fromIndex + 1, toIndex);
								result.append(columnVal, eqIndex + 1, toIndex);
							}
							break;
						case 2:
							choices = parseChoices(columnVal, fromIndex + 1);

							int[] choice = viewEntry.isCategory() ? choices[0] : choices[1];
							result.append(columnVal, choice[0], choice[1]);

							break;
					}

					break;
				case 'G':
					// @IsExpandable
					// This is a UI function that changes based on the expanded/collapsed state of
					// the entry
					// in the Notes client. This kind of behavior could be better done without
					// @functions
					// on the web, so it's not really worth implementing

					// Blank
					break;
				default:
					result.append(columnVal, fromIndex, toIndex);
					break;
			}

			start_pos = columnVal.indexOf(SPECIAL_TEXT_START, toIndex + 1);
			if (start_pos == -1) {
				break;
			}

			// Append any intermediary text
			if (start_pos - toIndex > 1) {
				result.append(columnVal, toIndex + 1, start_pos);
			}

			toIndex = columnVal.indexOf(SPECIAL_TEXT_END, start_pos);
		}

		// Append any remaining text
		if(toIndex > -1) {
			result.append(columnVal, toIndex + 1, columnVal.length());
		} else {
			// Malformed: unclosed special text block, append the rest as-is
			result.append(columnVal, start_pos, columnVal.length());
		}

		return result.toString();
	}

	/**
	 * Finds the start/end positions of the choices from the provided pattern.
	 * 
	 * @param pattern   the special-text pattern to parse
	 * @param fromIndex the starting point to parse
	 * @return an array of two-element int arrays representing the choices
	 */
	private static int[][] parseChoices(final String pattern, int fromIndex) {
		// First character is a type code, and is then followed by a single integer
		// indicating number of choices.
		// Each of those is a Pascal-ish string like "<len>=<value>" with semicolons
		// delimiting them
		// e.g.: D3;5=opt 1;5=opt 2;5=opt 3

		final int choiceCount = pattern.charAt(fromIndex) - ASCII_START;
		final int[][] result;
		switch (choiceCount) {
			case 1:
				result = ONE_CHOICE.get();
				break;
			case 2:
				result = TWO_CHOICES.get();
				break;
			case 3:
				result = THREE_CHOICES.get();
				break;
			default:
				result = new int[choiceCount][];
		}

		int workingBase = fromIndex + 2;
		for (int i = 0; i < choiceCount; i++) {
			final int eqIndex = pattern.indexOf('=', workingBase);
			final int choiceLen = parseInt(pattern, workingBase, eqIndex);
			result[i][0] = eqIndex + 1;
			result[i][1] = eqIndex + 1 + choiceLen;

			// Move past the next semicolon
			if (i < choiceCount - 1) {
				workingBase = eqIndex + 1 + choiceLen + 1;
			}
		}

		return result;
	}

	private static void interpolateChoice(String working, int[] choice, int count,
			StringBuilder result) {
		if (count < 10) {
			char newVal = (char) (count + ASCII_START);
			for (int i = choice[0]; i < choice[1]; i++) {
				char c = working.charAt(i);
				result.append(c == '%' ? newVal : c);
			}
		} else {
			String choiceText = working.substring(choice[0], choice[1]);
			choiceText = choiceText.replace("%", toString(count)); //$NON-NLS-1$
			result.append(choiceText);
		}
	}

	static int parseInt(String working, int startPos, int endPos) {
		if (endPos - startPos == 1) {
			return (int) (working.charAt(startPos) - ASCII_START);
		} else {
			int result = 0;
			for (int i = startPos; i < endPos; i++) {
				result = result * 10 + (working.charAt(i) - ASCII_START);
			}
			return result;
		}
	}

	private static void appendReplacing(String working, int startPos, int endPos, char needle,
			String newNeedle, StringBuilder result) {
		int workingStart = startPos;
		while (true) {
			int needlePos = working.indexOf(needle, workingStart);
			if (needlePos > -1 && needlePos < endPos) {
				result.append(working, workingStart, needlePos);
				result.append(newNeedle);
				workingStart = needlePos + 1;
			} else {
				// Append the rest
				result.append(working, workingStart, endPos);
				return;
			}
		}
	}

	private static String toString(int i) {
		if (i >= 0 && i < SMALL_INTEGERS.length) {
			return SMALL_INTEGERS[i];
		}
		return Integer.toString(i);
	}
	
	private static int indexOf(String haystack, int needle, int fromIndex, int toIndex) {
		int pos = haystack.indexOf(needle, fromIndex);
		return pos >= toIndex ? -1 : pos;
	}
}
