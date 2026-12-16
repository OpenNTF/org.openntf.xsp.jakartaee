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
package model;

import java.util.List;
import java.util.stream.Stream;

import org.openntf.xsp.jakarta.nosql.communication.driver.DominoConstants;
import org.openntf.xsp.jakarta.nosql.mapping.extension.DominoRepository;
import org.openntf.xsp.jakarta.nosql.mapping.extension.RepositoryProvider;

import jakarta.nosql.Column;
import jakarta.nosql.Entity;
import jakarta.nosql.Id;

@Entity
public record Memo(
	@Id String documentId,
	@Column String subject,
	@Column String body,
	@Column List<String> sendTo,
	@Column(DominoConstants.FIELD_FOLDERREFERENCES) List<String> folderRefs
) {
	@RepositoryProvider("devMail")
	public interface MailfileRepository extends DominoRepository<Memo, String> {
		Stream<Memo> findBySubject(String subject);
	}
	
	public interface Repository extends DominoRepository<Memo, String> {
		Stream<Memo> findBySubject(String subject);
	}
}
