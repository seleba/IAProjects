package com.test.pluralit.repository;

import com.test.pluralit.model.DocumentProcess;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

public interface ProcessRepository extends JpaRepository<DocumentProcess, String> {
}
