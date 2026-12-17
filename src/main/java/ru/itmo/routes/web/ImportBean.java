package ru.itmo.routes.web;

import jakarta.annotation.PostConstruct;
import jakarta.ejb.EJBException;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.servlet.http.Part;
import ru.itmo.routes.domain.ImportOperation;
import ru.itmo.routes.service.ImportService;
import java.io.IOException;
import java.io.Serializable;
import java.util.List;

@Named
@ViewScoped
public class ImportBean implements Serializable {
    @Inject private ImportService service;
    private transient Part file;
    private List<ImportOperation> operations;

    @PostConstruct
    public void reload() {
        try {
            operations = service.history();
        } catch (EJBException exception) {
            operations = null;
        }
    }

    public void upload() {
        FacesContext context = FacesContext.getCurrentInstance();
        if (file == null) {
            context.addMessage(null, new FacesMessage(FacesMessage.SEVERITY_ERROR, "Выберите JSON-файл", null));
            return;
        }
        try (var input = file.getInputStream()) {
            ImportOperation result = service.run(fileName(file.getSubmittedFileName()), input.readAllBytes());
            String message = switch (result.getStatus()) {
                case SUCCESS -> "Импорт #" + result.getId() + ": добавлено маршрутов — " + result.getAddedCount();
                case COMMITTING -> "Маршруты добавлены. Файл станет доступен после переноса в хранилище. Обновите историю позже.";
                case FAILED -> result.getError();
                default -> "Импорт ещё выполняется. Обновите историю позже.";
            };
            boolean failed = result.getStatus() == ImportOperation.Status.FAILED;
            context.addMessage(null, new FacesMessage(failed ? FacesMessage.SEVERITY_ERROR : FacesMessage.SEVERITY_INFO, message, null));
            reload();
        } catch (EJBException exception) {
            context.addMessage(null, new FacesMessage(FacesMessage.SEVERITY_ERROR,
                    "Не удалось получить результат импорта. Проверьте историю после восстановления связи с базой данных.", null));
        } catch (IOException exception) {
            context.addMessage(null, new FacesMessage(FacesMessage.SEVERITY_ERROR, "Не удалось прочитать загруженный файл", null));
        } finally {
            file = null;
        }
    }

    static String fileName(String submitted) {
        if (submitted == null) return "routes.json";
        int separator = Math.max(submitted.lastIndexOf('/'), submitted.lastIndexOf('\\'));
        String name = submitted.substring(separator + 1).replaceAll("\\p{Cc}", "");
        if (name.isBlank() || name.equals(".") || name.equals("..")) return "routes.json";
        return name.codePointCount(0, name.length()) > 255 ? name.substring(0, name.offsetByCodePoints(0, 255)) : name;
    }

    public Part getFile() { return file; }
    public void setFile(Part file) { this.file = file; }
    public List<ImportOperation> getOperations() { return operations; }
}
