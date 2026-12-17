package ru.itmo.routes.web;

import jakarta.ejb.EJBException;
import jakarta.inject.Inject;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ru.itmo.routes.domain.ImportOperation;
import ru.itmo.routes.service.ImportService;
import ru.itmo.routes.storage.ImportStorage;
import ru.itmo.routes.storage.StorageException;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@WebServlet("/import/download")
public class ImportDownloadServlet extends HttpServlet {
    @Inject private ImportService service;
    @Inject private ImportStorage storage;

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        long id;
        try {
            id = Long.parseLong(request.getParameter("id"));
        } catch (NumberFormatException exception) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        try {
            ImportOperation operation = service.downloadable(id);
            if (operation == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            try (var stream = storage.open(operation.getObjectKey())) {
                response.setContentType("application/json");
                response.setContentLengthLong(operation.getFileSize());
                response.setHeader("X-Content-Type-Options", "nosniff");
                response.setHeader("Content-Disposition", disposition(operation.getFileName()));
                stream.transferTo(response.getOutputStream());
            }
        } catch (EJBException | StorageException exception) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Файл временно недоступен");
        }
    }

    static String disposition(String fileName) {
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20").replace("*", "%2A");
        return "attachment; filename=\"routes.json\"; filename*=UTF-8''" + encoded;
    }
}
