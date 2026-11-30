package com.suin.fincoach.nlparse.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MerchantNormalizerTest {

	@Test
	void genericNounsAreNotMerchants() {
		assertTrue(MerchantNormalizer.isGeneric("편의점"));
		assertTrue(MerchantNormalizer.isGeneric(" 약국 "));
		assertTrue(MerchantNormalizer.isGeneric("미용실"));
		assertTrue(MerchantNormalizer.isGeneric(null));
		assertFalse(MerchantNormalizer.isGeneric("스타벅스"));
		assertFalse(MerchantNormalizer.isGeneric("GS25"));
	}

	@Test
	void aliasesCollapseToOneCacheKey() {
		assertEquals("스타벅스", MerchantNormalizer.canonical("스벅"));
		assertEquals(MerchantNormalizer.cacheKey("스벅"), MerchantNormalizer.cacheKey("스타벅스"));
		assertEquals(MerchantNormalizer.cacheKey("스타 벅스"), MerchantNormalizer.cacheKey("스타벅스"));
		assertEquals(MerchantNormalizer.cacheKey("Starbucks"), MerchantNormalizer.cacheKey("스타벅스"));
		assertEquals("동네국밥", MerchantNormalizer.canonical(" 동네국밥 "));
	}
}
