package pluralisconseil.sn.pluralisEtatFin.api.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import org.springframework.web.multipart.MultipartFile;
import pluralisconseil.sn.pluralisEtatFin.api.mappers.ModelExcelMapper;
import pluralisconseil.sn.pluralisEtatFin.api.models.Response;
import pluralisconseil.sn.pluralisEtatFin.api.models.ModelExcelDto;
import pluralisconseil.sn.pluralisEtatFin.exceptions.NotFoundException;
import pluralisconseil.sn.pluralisEtatFin.helpers.ExcelTemplateService;
import pluralisconseil.sn.pluralisEtatFin.helpers.ExcelToPdfConverter;
import pluralisconseil.sn.pluralisEtatFin.helpers.HelperService;
import pluralisconseil.sn.pluralisEtatFin.services.interfaces.ModelExcelService;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.Objects;

@Slf4j
@RestController
@RequestMapping("models")
@RequiredArgsConstructor
@CrossOrigin("*")
public class ModelExcelRestController {
    private final ModelExcelService service;
    private final ExcelTemplateService excelTemplateService;
    private final HelperService helperService;
    private final ExcelToPdfConverter excelToPdfConverter;
    private final ModelExcelMapper mapper;


    @Operation(summary = "Creer un model", description = "Cet uri prend un model et le sauvegarde")
    @ApiResponses(value = {@ApiResponse(responseCode = "201", description = "Success"), @ApiResponse(responseCode = "400", description = "Request sent by the client was syntactically incorrect"), @ApiResponse(responseCode = "500", description = "Internal server error during request processing")})
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Response<Object> createModelExcel(@RequestPart("excel") MultipartFile excel,
                                             @RequestPart String name
                                             ) {
        try {
            String path = helperService.saveFile(0, "modele", excel);
            if (path!=null){
                var isExisteEntreprise = service.getName(name);
                if (isExisteEntreprise!=null){
                    return Response.duplicateReference().setMessage("Le modele `"+name+"` existe deja");
                }
                var model = new ModelExcelDto();
                model.setName(name);
                model.setExcelPath(path);
                model.setActive(true);
                var dto = service.create(model);
                return Response.ok().setPayload(dto).setMessage("Model excel cree");
            }else {
                return Response.exception().setMessage("Une erreur est survenu lors de l'enregistrement du fichier");
            }
        } catch (Exception ex) {
            log.error("Echec de la requete ({})", "ModelExcelRestController", ex);
            return Response.badRequest().setMessage(ex.getMessage());
        }
    }

    @Operation(summary = "Modifier un model", description = "Cet uri prend un model et modifi sa reference dans la base de donnees")
    @PutMapping(value="/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.OK)
    public Response<Object> updateModelExcel(@Parameter(name = "id", description = "l'id du model a mettre a jour") @PathVariable("id") Long id,
                                             @RequestParam String name,
                                             @RequestParam int part) {
        try {
            var isExisteEntreprise = service.getName(name);
//            if (excel.isEmpty())
//                return Response.invalidCredentials().setMessage("Veuillez renseigner le fichier");

            if (isExisteEntreprise!=null && !Objects.equals(isExisteEntreprise.getId(), id)){
                return Response.duplicateReference().setMessage("Le modele `"+name+"` existe deja");
            }

            var dto_entity=service.get(id);
            if (dto_entity.getPart() != part)
                excelTemplateService.setPartModelExcel(dto_entity.getExcelPath(), part);

            var model = new ModelExcelDto();
            model.setId(id);
            model.setName(name);
            model.setExcelPath(dto_entity.getExcelPath());
            model.setPart(part);
            model.setActive(dto_entity.getActive());
            var dto = service.update(model);
            return Response.ok().setPayload(dto).setMessage("Model excel modifier");
        } catch (Exception ex) {
            log.error("Echec de la requete ({})", "ModelExcelRestController", ex);
            return Response.badRequest().setMessage(ex.getMessage());
        }
    }

    @Operation(summary = "Recuperer un model", description = "Cet uri permet de recuperer un model, il prend un id en parametre")
    @ApiResponses(value = {@ApiResponse(responseCode = "200"), @ApiResponse(responseCode = "400"), @ApiResponse(responseCode = "404"), @ApiResponse(responseCode = "500")})
    @GetMapping("/{id}")
    @ResponseStatus(HttpStatus.OK)
    public Response<Object> getModelExcel(@Parameter @PathVariable Long id) {
        try {
            var dto = service.get(id);
            return Response.ok().setPayload(dto).setMessage("Model excel trouvé");
        } catch (Exception ex) {
            log.error("Echec de la requete ({})", "ModelExcelRestController", ex);
            return Response.badRequest().setMessage(ex.getMessage());
        }
    }

    //    @Operation(summary = "Liste des controle", description = "Cet uri permet de recuperer un controle, il prend un id en parametre")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Success"), @ApiResponse(responseCode = "400", description = "Request sent by the client was syntactically incorrect"), @ApiResponse(responseCode = "404", description = "Resource access does not exist"), @ApiResponse(responseCode = "500", description = "Internal server error during request processing")})
    @GetMapping("/{id}/page-names")
    @ResponseStatus(HttpStatus.OK)
    public Response<Object> getPageModelNames(@Parameter @PathVariable Long id) {
        try {
            var dto = service.get(id);
            var names=excelTemplateService.getExcelPageNames(dto.getExcelPath());
            return Response.ok().setPayload(names).setMessage("Pages du modele");
        } catch (Exception ex) {
            log.error("Echec de la requete ({})", "ModelExcelRestController", ex);
            return Response.badRequest().setMessage(ex.getMessage());
        }
    }


    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Success"), @ApiResponse(responseCode = "400", description = "Request sent by the client was syntactically incorrect"), @ApiResponse(responseCode = "404", description = "Resource access does not exist"), @ApiResponse(responseCode = "500", description = "Internal server error during request processing")})
    @GetMapping("/{id}/excel")
    @ResponseStatus(HttpStatus.OK)
    public ResponseEntity<Object> downloadFile(@Parameter @PathVariable Long id) {

        try {
            var dto=service.get(id);

            File file = new File(dto.getExcelPath());
            if (!file.exists()) {
                throw  new NotFoundException("Fichier inexistant!");
            }

            Path path = Paths.get(file.getAbsolutePath());
            byte[] data = Files.readAllBytes(path);

            HttpHeaders headers = new HttpHeaders();
            headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + dto.getName().replace(" ", "_") + ".xlsx");
            headers.setContentType(MediaType.parseMediaType(
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
            headers.setContentLength(data.length);

            return ResponseEntity.ok()
                    .headers(headers)
                    .body(data);
        } catch (NotFoundException ex){
            return null;
        } catch (Exception ex){
            log.error("Echec de la requete ({})", "ModelExcelRestController", ex);
            return ResponseEntity.badRequest()
                                .build();
        }

    }

    @Operation(summary = "Exporter le model en pdf", description = "Retourne le pdf de toutes les pages du model, imprimees avec ses parametres PDF")
    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> exportPdf(@Parameter @PathVariable Long id) {
        return exportPdfPages(id, null);
    }

    @Operation(summary = "Exporter des pages du model en pdf", description = "Retourne le pdf des pages choisies du model (dans l'ordre du fichier), imprimees avec ses parametres PDF")
    @PostMapping("/{id}/pdf")
    public ResponseEntity<byte[]> exportPdfPages(@Parameter @PathVariable Long id, @RequestBody(required = false) List<String> pagesNames) {
        try {
            var dto = service.get(id);
            var pages = excelTemplateService.getExcelPageNames(dto.getExcelPath()).stream()
                    .filter(nm -> !nm.toLowerCase().contains("evaluation warning")).toList();
            if (pagesNames != null) {
                var wanted = pagesNames.stream().map(String::toLowerCase).collect(java.util.stream.Collectors.toSet());
                pages = pages.stream().filter(nm -> wanted.contains(nm.toLowerCase())).toList();
                if (pages.isEmpty()) return ResponseEntity.badRequest().build();
            }
            var export = excelToPdfConverter.export(dto.getExcelPath(), pages, id);
            if (export == null || export.pdf() == null || export.pdf().length == 0) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
            }
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + dto.getName().replace(" ", "_") + ".pdf")
                    .contentType(MediaType.APPLICATION_PDF)
                    .body(export.pdf());
        } catch (Exception ex) {
            log.error("Echec de la requete ({})", "ModelExcelRestController", ex);
            return ResponseEntity.badRequest().build();
        }
    }

    /** The sheets of an Excel file sent for the occasion: nothing is stored, the temporary copy is deleted at once. */
    @Operation(summary = "Lister les pages d'un fichier excel envoye", description = "Retourne les noms des feuilles du fichier, sans le conserver")
    @PostMapping(value = "/excel-pages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Response<Object>> excelPages(@RequestPart("excel") MultipartFile excel) {
        Path temp = null;
        try {
            temp = Files.createTempFile("pdf_excel_", ".xlsx");
            excel.transferTo(temp);
            var pages = excelTemplateService.getExcelPageNames(temp.toString()).stream()
                    .filter(nm -> !nm.toLowerCase().contains("evaluation warning")).toList();
            return ResponseEntity.ok(Response.ok().setPayload(pages));
        } catch (Exception ex) {
            log.error("Echec de la requete ({})", "ModelExcelRestController", ex);
            return ResponseEntity.badRequest().body(Response.badRequest().setMessage("Fichier Excel illisible"));
        } finally {
            deleteQuietly(temp);
        }
    }

    /** PDF of an Excel file sent for the occasion, printed with the settings of the chosen model. Nothing is stored. */
    @Operation(summary = "Convertir un fichier excel en pdf avec les parametres d'un model", description = "Le fichier est converti a la volee avec les parametres PDF du model, puis supprime")
    @PostMapping(value = "/{id}/pdf-file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> exportPdfFromFile(@Parameter @PathVariable Long id,
                                                    @RequestPart("excel") MultipartFile excel,
                                                    @RequestParam(value = "pages", required = false) String pagesJson) {
        Path temp = null;
        try {
            // one single part holding a JSON array: Tomcat caps the number of multipart parts
            List<String> pagesNames = pagesJson == null || pagesJson.isBlank() ? null
                    : new com.fasterxml.jackson.databind.ObjectMapper().readValue(pagesJson,
                        new com.fasterxml.jackson.core.type.TypeReference<List<String>>() { });
            service.get(id);   // the model must exist
            temp = Files.createTempFile("pdf_excel_", ".xlsx");
            excel.transferTo(temp);
            var pages = excelTemplateService.getExcelPageNames(temp.toString()).stream()
                    .filter(nm -> !nm.toLowerCase().contains("evaluation warning")).toList();
            if (pagesNames != null && !pagesNames.isEmpty()) {
                var wanted = pagesNames.stream().map(String::toLowerCase).collect(java.util.stream.Collectors.toSet());
                pages = pages.stream().filter(nm -> wanted.contains(nm.toLowerCase())).toList();
            }
            if (pages.isEmpty()) return ResponseEntity.badRequest().build();
            var export = excelToPdfConverter.export(temp.toString(), pages, id);
            if (export == null || export.pdf() == null || export.pdf().length == 0) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
            }
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=converted.pdf")
                    .header("X-Pdf-Sheets", String.valueOf(export.sheets()))
                    .header("X-Pdf-Model-Settings", String.valueOf(export.sheetsWithModelSettings()))
                    .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "X-Pdf-Sheets, X-Pdf-Model-Settings")
                    .contentType(MediaType.APPLICATION_PDF)
                    .body(export.pdf());
        } catch (Exception ex) {
            log.error("Echec de la requete ({})", "ModelExcelRestController", ex);
            return ResponseEntity.badRequest().build();
        } finally {
            deleteQuietly(temp);
        }
    }

    private static void deleteQuietly(Path path) {
        if (path == null) return;
        try { Files.deleteIfExists(path); } catch (IOException ignored) { }
    }

    @Operation(summary = "Lister tout les models", description = "Cet uri prend des parametres de filtre et de page et retourn la page correspondante")
    @ApiResponses(value = {@ApiResponse(responseCode = "200"), @ApiResponse(responseCode = "500")})
    @GetMapping("/all")
    @ResponseStatus(HttpStatus.OK)
    public Response<Object> getAllModelExcels(@RequestParam Map<String, String> searchParams, Pageable pageable) {
        var page = service.getAll(searchParams, pageable);
        Response.PageMetadata metadata = Response.PageMetadata.builder().number(page.getNumber()).totalElements(page.getTotalElements()).size(page.getSize()).totalPages(page.getTotalPages()).build();
        return Response.ok().setPayload(page.getContent()).setMetadata(metadata);
    }

    @Operation(summary = "Supprimer un model", description = "Cet uri supprimer l'model correspondant a l'id passer")
    @ApiResponses(value = {@ApiResponse(responseCode = "204"), @ApiResponse(responseCode = "400"), @ApiResponse(responseCode = "404"), @ApiResponse(responseCode = "500")})
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteModelExcel(@PathVariable("id") Long id) {
        try {
            ModelExcelDto dto = service.get(id);
            service.delete(id);
            helperService.remove(dto.getExcelPath());
        } catch (Exception e) {
            log.error("Echec de la requete ({})", "ModelExcelRestController", e);
            throw new RuntimeException(e);
        }
    }
}
