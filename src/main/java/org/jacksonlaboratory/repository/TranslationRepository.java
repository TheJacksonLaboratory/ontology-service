package org.jacksonlaboratory.repository;

import io.micronaut.data.annotation.Join;
import io.micronaut.data.annotation.Repository;
import io.micronaut.data.repository.CrudRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.jacksonlaboratory.model.entity.OntologyTerm;
import org.jacksonlaboratory.model.entity.Translation;
import java.util.Collection;
import java.util.List;

@Repository
public interface TranslationRepository extends CrudRepository<@Valid Translation, @NotNull Long> {

	List<Translation> findAllByTerm(@NotNull OntologyTerm term);

	/**
	 * Find the translations of several terms in one query, with each translation's term loaded
	 * @param terms Terms to find translations for
	 * @return The translations of all the terms, in no particular order
	 */
	@Join("term")
	List<Translation> findAllByTermIn(@NotNull Collection<OntologyTerm> terms);
}
