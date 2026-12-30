package com.sabrinadecker.scheduling.web;

import com.sabrinadecker.scheduling.service.PersonalBlockService;
import com.sabrinadecker.scheduling.web.dto.PersonalBlockRequest;
import com.sabrinadecker.scheduling.web.dto.PersonalBlockResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/personal-blocks")
public class PersonalBlockController {

    private final PersonalBlockService personalBlockService;

    public PersonalBlockController(PersonalBlockService personalBlockService) {
        this.personalBlockService = personalBlockService;
    }

    @GetMapping
    public List<PersonalBlockResponse> list() {
        return personalBlockService.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonalBlockResponse create(@Valid @RequestBody PersonalBlockRequest request) {
        return personalBlockService.create(request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        personalBlockService.delete(id);
    }
}
