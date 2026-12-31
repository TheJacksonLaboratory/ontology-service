package org.jacksonlaboratory.service

import io.micronaut.test.annotation.MockBean
import io.micronaut.test.extensions.spock.annotation.MicronautTest
import jakarta.inject.Inject
import org.jacksonlaboratory.model.Language
import org.jacksonlaboratory.model.TranslationStatus
import org.jacksonlaboratory.model.entity.OntologyTerm
import org.jacksonlaboratory.model.entity.OntologyTermBuilder
import org.jacksonlaboratory.model.entity.Translation
import org.jacksonlaboratory.repository.TermRepository
import org.jacksonlaboratory.repository.TranslationRepository
import org.monarchinitiative.phenol.ontology.data.TermId
import spock.lang.Specification

@MicronautTest(environments=["test"])
class GraphServiceSpec extends Specification {

    @Inject
    GraphService graphService

    @Inject
    TermRepository termRepository

    @Inject
    TranslationRepository translationRepository;


    void 'test graph service get ontology'() {
        when:
        def ontology = graphService.getOntology()
        then:
        ontology.getTerms().size() == 6
    }

    void 'test graph service get most recent termid'() {
        when:
        def term = graphService.getMostRecentTermId(TermId.of("HP:0001523"))
        then:
        term.get() == TermId.of("HP:0000005")
    }

    void 'test graph service get parents'() {
        when:
            def terms = graphService.getParents(TermId.of("HP:0000004"))
        then:
            1 * termRepository.findByTermIdIn(_) >> [new OntologyTermBuilder(TermId.of("HP:000001"), "Test term").createOntologyTerm()];
            terms.size() == 1
    }

    void 'test graph service get children none'() {
        when:
        def terms = graphService.getChildren(TermId.of("HP:0000001"))
        then:
        1 * termRepository.findByTermIdIn(_) >> []
        terms.size() == 0
    }

    void 'test graph service get children some'() {
        when:
        def terms = graphService.getChildren(TermId.of("HP:0000001"))
        then:
        _ * termRepository.findByTermIdIn(_) >> [
                new OntologyTermBuilder(TermId.of("HP:000002"),"Zero Term" ).createOntologyTerm(),
                new OntologyTermBuilder(TermId.of("HP:000002"), "Beta Term").createOntologyTerm(),
                new OntologyTermBuilder(TermId.of("HP:000003"), "Sigma Term").createOntologyTerm()];
        terms.size() == 3
        terms.get(0).getName() == "Beta Term"
        terms.get(1).getName() == "Sigma Term"
    }


    void 'test graph service descendant count'() {
        when:
        def count = graphService.getDescendantCount(TermId.of("HP:0000001"))
        then:
        count == 4
    }

    void 'test graph service get descendants'() {
        when:
        def terms = graphService.getDescendants(TermId.of("HP:0000001"))
        then:
        _ * termRepository.findByTermIdIn(_) >> [
                new OntologyTermBuilder(TermId.of("HP:000001"),"Alpha term").createOntologyTerm(),
                new OntologyTermBuilder(TermId.of("HP:000002"),"Beta term").createOntologyTerm(),
                new OntologyTermBuilder(TermId.of("HP:000003"),"Zeta term").createOntologyTerm()];
        terms.size() == 3
    }


    void 'test graph service add unpack'() {
        when:
        def u = graphService.unpack(l, false)
        then:
        _ * termRepository.findByTermIdIn(_) >> []
        u.size() == 0
        where:
        l << [[TermId.of("HP:00001")], []]
    }

    void 'test graph service ancestors carry parent ids'() {
        when:
        def terms = graphService.getAncestors(TermId.of("HP:0000003"))
        then:
        _ * termRepository.findByTermIdIn(_) >> [
                new OntologyTermBuilder(TermId.of("HP:0000001"), "Alpha term").createOntologyTerm(),
                new OntologyTermBuilder(TermId.of("HP:0000002"), "Beta term").createOntologyTerm()];
        terms.size() == 2
        terms.find { it.name == "Alpha term" }.parents == []
        terms.find { it.name == "Beta term" }.parents == ["HP:0000001"]
    }

    void 'test graph service children omit parent ids'() {
        when:
        def terms = graphService.getChildren(TermId.of("HP:0000001"))
        then:
        _ * termRepository.findByTermIdIn(_) >> [
                new OntologyTermBuilder(TermId.of("HP:0000002"), "Beta term").createOntologyTerm()];
        terms.get(0).parents == null
    }

    void 'test graph service add translation'() {
        when:
        def u = graphService.addTranslations(l)
        then:
        1 * translationRepository.findAllByTermIn(_) >> [new Translation(l[0], Language.EN, "Bad things", "", TranslationStatus.OFFICIAL)]
        u.size() == 1
        u.get(0).getTranslations().size() == 1
        u.get(0).getTranslations()[0].name == "Bad things"
        where:
        l = [new OntologyTermBuilder(TermId.of("HP:000001"), "Basic Term").createOntologyTerm()]
    }

    void 'test graph service add translations matches each term to its own'() {
        given:
        def terms = ["HP:0000001", "HP:0000002", "HP:0000003"].collect {
            new OntologyTermBuilder(TermId.of(it), "Term " + it).createOntologyTerm()
        }
        when:
        def u = graphService.addTranslations(terms)
        then:
        1 * translationRepository.findAllByTermIn(_) >> [
                new Translation(terms[2], Language.NL, "three", "", TranslationStatus.OFFICIAL),
                new Translation(terms[0], Language.NL, "one", "", TranslationStatus.OFFICIAL)]
        u*.id == ["HP:0000001", "HP:0000002", "HP:0000003"]
        u*.translations*.name == [["one"], [], ["three"]]
    }

    void 'test graph service add translations queries in batches'() {
        given:
        def terms = (1..2500).collect {
            new OntologyTermBuilder(TermId.of(String.format("HP:%07d", it)), "Term " + it).createOntologyTerm()
        }
        def batches = []
        when:
        def u = graphService.addTranslations(terms)
        then:
        _ * translationRepository.findAllByTermIn(_) >> { args -> batches << args[0].size(); [] }
        batches == [1000, 1000, 500]
        u.size() == 2500
    }



    @MockBean(TermRepository)
    TermRepository termRepository() {
        Mock(TermRepository)
    }

    @MockBean(TranslationRepository)
    TranslationRepository translationRepository() {
        Mock(TranslationRepository)
    }
}
