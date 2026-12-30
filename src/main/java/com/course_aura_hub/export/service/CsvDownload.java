package com.course_aura_hub.export.service;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.function.Consumer;

/** Sends a CSV file as a download. */
public final class CsvDownload {

    private CsvDownload() {
    }

    /** Callers check access and filters first: once the CSV starts, errors can't become a JSON response. */
    public static void write(HttpServletResponse response, String name, Consumer<Writer> body) throws IOException {
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(name + "-" + LocalDate.now() + ".csv").build().toString());
        Writer out = new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8);
        // A byte-order mark makes Excel read the file as UTF-8, so Khmer names survive
        out.write('﻿');
        body.accept(out);
        out.flush();
    }
}
