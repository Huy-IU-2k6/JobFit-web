package com.jobfit.job;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobfit.common.HtmlSanitizer;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ForbiddenException;
import com.jobfit.common.exception.ResourceNotFoundException;
import com.jobfit.job.dto.SavedSearchResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business logic for candidate saved multi-criteria search presets stored as MySQL JSON.
 */
@Service
@RequiredArgsConstructor
public class SavedSearchService {

    private final SavedSearchRepository savedSearchRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    /**
     * Lists all saved search presets owned by the authenticated user, newest first.
     */
    @Transactional(readOnly = true)
    public List<SavedSearchResponse> getSavedSearches(Long userId) {
        return savedSearchRepository.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(SavedSearchResponse::from)
                .toList();
    }

    /**
     * Validates JSON syntax and creates a new saved search preset.
     */
    @Transactional
    public SavedSearchResponse createSavedSearch(Long userId, String name, String criteriaJson) {
        String cleanName = HtmlSanitizer.sanitizePlainText(name);
        if (cleanName.isBlank()) {
            throw new BadRequestException("INVALID_SEARCH_NAME", "Search preset name is required.");
        }
        String validatedJson = validateJson(criteriaJson);

        SavedSearch search = new SavedSearch();
        search.setUserId(userId);
        search.setName(cleanName);
        search.setCriteriaJson(validatedJson);
        search.setCreatedAt(LocalDateTime.now(clock));

        return SavedSearchResponse.from(savedSearchRepository.save(search));
    }

    /**
     * Renames a saved search preset after enforcing anti-IDOR ownership.
     */
    @Transactional
    public SavedSearchResponse renameSavedSearch(Long userId, Long id, String newName) {
        String cleanName = HtmlSanitizer.sanitizePlainText(newName);
        if (cleanName.isBlank()) {
            throw new BadRequestException("INVALID_SEARCH_NAME", "Search preset name is required.");
        }

        SavedSearch search = savedSearchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("SavedSearch", id));
        if (!userId.equals(search.getUserId())) {
            throw new ForbiddenException("You do not own this saved search.");
        }

        search.setName(cleanName);
        return SavedSearchResponse.from(savedSearchRepository.save(search));
    }

    /**
     * Deletes a saved search preset after enforcing anti-IDOR ownership.
     */
    @Transactional
    public void deleteSavedSearch(Long userId, Long id) {
        SavedSearch search = savedSearchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("SavedSearch", id));
        if (!userId.equals(search.getUserId())) {
            throw new ForbiddenException("You do not own this saved search.");
        }
        savedSearchRepository.delete(search);
    }

    private String validateJson(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            throw new BadRequestException("INVALID_CRITERIA_JSON", "Search criteria JSON is required.");
        }
        String trimmed = rawJson.trim();
        try {
            objectMapper.readTree(trimmed);
            return trimmed;
        } catch (JsonProcessingException ex) {
            throw new BadRequestException("INVALID_CRITERIA_JSON", "Search criteria must be valid JSON.");
        }
    }
}
