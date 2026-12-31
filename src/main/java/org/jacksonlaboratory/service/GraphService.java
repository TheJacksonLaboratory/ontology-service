package org.jacksonlaboratory.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.micronaut.context.annotation.Value;
import jakarta.inject.Singleton;
import org.jacksonlaboratory.ingest.OntologyDataResolver;
import org.jacksonlaboratory.model.dto.SimpleOntologyTerm;
import org.jacksonlaboratory.model.entity.OntologyTerm;
import org.jacksonlaboratory.model.entity.OntologyTermBuilder;
import org.jacksonlaboratory.model.entity.Translation;
import org.jacksonlaboratory.repository.TermRepository;
import org.jacksonlaboratory.repository.TranslationRepository;
import org.monarchinitiative.phenol.io.OntologyLoader;
import org.monarchinitiative.phenol.ontology.data.Identified;
import org.monarchinitiative.phenol.ontology.data.MinimalOntology;
import org.monarchinitiative.phenol.ontology.data.Term;
import org.monarchinitiative.phenol.ontology.data.TermId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.annotation.PostConstruct;
import javax.transaction.Transactional;
import java.io.File;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Stores a {@link MinimalOntology} and provides associated methods for traversal
 */
@Singleton
@Transactional
public class GraphService {

	private final static Logger log = LoggerFactory.getLogger(GraphService.class);
	/** Maximum number of terms per translation query. */
	private static final int TRANSLATION_BATCH_SIZE = 1000;
	private MinimalOntology ontology;
	private final TermRepository termRepository;
	private final TranslationRepository translationRepository;

	private OntologyDataResolver dataResolver;

	@Value("${ontology}") String ontologyName;
	@Value("${workingdir}") String directory;

	@Value("${international}")
	boolean international;

	public GraphService(TermRepository termRepository, TranslationRepository translationRepository) {
		this.termRepository = termRepository;
		this.translationRepository = translationRepository;
	}

	public Optional<TermId> getMostRecentTermId(TermId termId){
		Optional<Term> term = this.ontology.termForTermId(termId);
		return term.map(Identified::id);
	}


	public List<SimpleOntologyTerm> getParents(TermId termId) {
		Collection<TermId> termIdList = this.ontology.graph().extendWithParents(termId, false);
		return unpack(termIdList, false);
	}

	public List<SimpleOntologyTerm> getChildren(TermId termId) {
		Collection<TermId> termIdList = this.ontology.graph().extendWithChildren(termId, false);
		return unpack(termIdList, false);
	}

	public List<SimpleOntologyTerm> getDescendants(TermId termId){
		Collection<TermId> termIdList = this.ontology.graph().extendWithDescendants(termId, false);
		return unpack(termIdList, false);
	}

	public List<SimpleOntologyTerm> getAncestors(TermId termId){
		Collection<TermId> termIdList = this.ontology.graph().extendWithAncestors(termId, false);
		return unpack(termIdList, true);
	}

	/**
	 * Fetch the terms for a collection of ids
	 * @param termIdList Ids of the terms to fetch
	 * @param withParents Whether to populate the immediate parent ids of each term
	 * @return The terms, sorted by name
	 */
	List<SimpleOntologyTerm> unpack(Collection<TermId> termIdList, boolean withParents){
		if (termIdList.isEmpty()){
			return Collections.emptyList();
		} else {
			Collection<OntologyTerm> termList = this.termRepository.findByTermIdIn(new ArrayList<>(termIdList));
			if (international){
				termList = addTranslations(termList);
			}
			Map<TermId, List<String>> parents = withParents ? parentIds(termIdList) : Map.of();
			return termList.stream()
					.map(term -> new SimpleOntologyTerm(term,
							withParents ? parents.getOrDefault(term.getTermId(), List.of()) : null))
					.sorted(Comparator.comparing(SimpleOntologyTerm::getName))
					.collect(Collectors.toList());
		}
	}

	/**
	 * Map term ids to the ids of their immediate parents
	 * @param termIdList Ids to look up, each of which must be present in the graph
	 * @return The parent ids of each term, sorted
	 */
	Map<TermId, List<String>> parentIds(Collection<TermId> termIdList){
		return termIdList.stream().distinct().collect(Collectors.toMap(id -> id,
				id -> this.ontology.graph().getParents(id).stream()
						.map(TermId::getValue).sorted().collect(Collectors.toList())));
	}

	/**
	 * Copy terms with their translations attached
	 * @param terms Terms to look up translations for
	 * @return The copies in the order given; a term without translations gets an empty list
	 */
	List<OntologyTerm> addTranslations(Collection<OntologyTerm> terms){
		List<OntologyTerm> termList = new ArrayList<>(terms);
		Map<TermId, List<Translation>> translations = new HashMap<>();
		for (int start = 0; start < termList.size(); start += TRANSLATION_BATCH_SIZE) {
			List<OntologyTerm> batch = termList.subList(start, Math.min(start + TRANSLATION_BATCH_SIZE, termList.size()));
			for (Translation translation : this.translationRepository.findAllByTermIn(batch)) {
				translations.computeIfAbsent(translation.getTerm().getTermId(), id -> new ArrayList<>()).add(translation);
			}
		}
		return termList.stream().map(term ->
				new OntologyTermBuilder(term.getTermId(), term.getName()).extendFromOntologyTerm(term)
						.setTranslations(translations.getOrDefault(term.getTermId(), List.of())).createOntologyTerm()
		).collect(Collectors.toList());
	}

	@JsonIgnore
	public int getDescendantCount(TermId termId){
		return this.ontology.graph().extendWithDescendants(termId, false).size();
	}

	public MinimalOntology getOntology() {
		return ontology;
	}

	public OntologyDataResolver getDataResolver() {
		return dataResolver;
	}

	@PostConstruct
	public void initialize() {
		log.info(String.format("Loading %s ontology json..", ontologyName));
		this.dataResolver = OntologyDataResolver.of(Path.of(directory), this.ontologyName);
		File file = new File(dataResolver.ontologyJson().toUri());
		this.ontology = OntologyLoader.loadOntology(file, ontologyName.toUpperCase());
		log.info("Finished loading ontology json.");
	}
}
