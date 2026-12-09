package com.jobfit.job;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SavedSearchService {

    private final SavedSearchRepository savedSearchRepository;

    @Transactional(readOnly = true)
    public List<SavedSearch> getSavedSearches(Long userId) {
        return savedSearchRepository.findAllByUserIdOrderByCreatedAtDesc(userId);
    }

    @Transactional
    public SavedSearch createSavedSearch(Long userId, String name, String criteriaJson) {
        if (name == null || name.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search name is required");
        }
        if (criteriaJson == null || criteriaJson.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "criteriaJson is required");
        }

        SavedSearch search = new SavedSearch();
        search.setUserId(userId);
        search.setName(name.trim());
        search.setCriteriaJson(criteriaJson.trim());
        search.setCreatedAt(LocalDateTime.now());

        return savedSearchRepository.save(search);
    }

    @Transactional
    public SavedSearch renameSavedSearch(Long userId, Long id, String newName) {
        if (newName == null || newName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search name is required");
        }
        SavedSearch search = savedSearchRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Saved search not found"));

        if (!userId.equals(search.getUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not owner of this saved search");
        }

        search.setName(newName.trim());
        return savedSearchRepository.save(search);
    }

    @Transactional
    public void deleteSavedSearch(Long userId, Long id) {
        SavedSearch search = savedSearchRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Saved search not found"));

        if (!userId.equals(search.getUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not owner of this saved search");
        }

        savedSearchRepository.delete(search);
    }
}
