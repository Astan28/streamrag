package dev.streamrag.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class KeywordQueryTests {

	@Test
	void joinsMeaningfulWordsWithOr() {
		assertThat(KeywordQuery.from("Co mówiono o żółtych Łodziach, a co o LODZIE?")).isEqualTo("mówiono | żółtych | łodziach | lodzie");
		assertThat(KeywordQuery.from("What is the playbook?")).isEqualTo("playbook");
	}

	@Test
	void removesQuerySyntax() {
		assertThat(KeywordQuery.from("foo' & !(bar) <-> baz:*")).isEqualTo("foo | bar | baz");
	}

	@Test
	void isEmptyWhenOnlyStopWordsRemain() {
		assertThat(KeywordQuery.from("Co to jest?")).isEmpty();
	}
}
