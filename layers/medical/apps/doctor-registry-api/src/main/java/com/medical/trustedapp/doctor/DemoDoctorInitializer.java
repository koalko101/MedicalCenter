package com.medical.trustedapp.doctor;

import java.util.List;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.medical.trustedapp.api.DoctorServiceInput;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(prefix = "app.demo-data", name = "enabled", havingValue = "true")
public class DemoDoctorInitializer implements ApplicationRunner {
    private static final String DEMO_NOTICE = "ДЕМО-ПРОФИЛЬ. Вымышленные данные для проверки приложения; это не реальные врачи и услуги.";

    private final DoctorRepository doctors;
    private final JsonMapper jsonMapper;

    public DemoDoctorInitializer(DoctorRepository doctors, JsonMapper jsonMapper) {
        this.doctors = doctors;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public void run(ApplicationArguments args) throws JacksonException {
        for (DemoDoctor demo : demoDoctors()) {
            DoctorEntity doctor = new DoctorEntity(
                    demo.subject(), demo.username(), demo.email(), demo.firstName(), demo.lastName(), null,
                    demo.phone(), demo.specialization(), demo.license(), DEMO_NOTICE + " " + demo.biography(),
                    demo.photoUrl(), demo.email(), demo.phone(), "Демонстрационные данные — адрес центра не указан",
                    demo.experienceYears(), jsonMapper.writeValueAsString(demo.services()), "[]", true);
            doctors.saveDemoIfAbsent(doctor).block();
        }
    }

    private static List<DemoDoctor> demoDoctors() {
        return List.of(
                new DemoDoctor("demo-doctor-therapist", "demo-therapist", "demo.therapist@example.invalid",
                        "Демо-врач", "Терапевт", "+10000000001", "Терапия", "DEMO-THERAPIST-001",
                        "Демонстрационное описание приёма терапевта и профилактических консультаций.",
                        "https://example.invalid/demo-therapist.jpg", 18,
                        List.of(
                                new DoctorServiceInput("Первичная консультация терапевта", "Демонстрационная услуга: беседа, сбор анамнеза и рекомендации.", "Демо: 45 BYN"),
                                new DoctorServiceInput("Повторная консультация", "Демонстрационная услуга для проверки повторного визита.", "Демо: 35 BYN"))),
                new DemoDoctor("demo-doctor-cardiologist", "demo-cardiologist", "demo.cardiologist@example.invalid",
                        "Демо-врач", "Кардиолог", "+10000000002", "Кардиология", "DEMO-CARDIO-001",
                        "Демонстрационное описание консультаций по сердечно-сосудистому здоровью.",
                        "https://example.invalid/demo-cardiologist.jpg", 15,
                        List.of(
                                new DoctorServiceInput("Консультация кардиолога", "Демонстрационная услуга: обсуждение жалоб и плана обследования.", "Демо: 55 BYN"),
                                new DoctorServiceInput("Разбор результатов обследования", "Демонстрационная услуга для проверки карточки специалиста.", "Демо: 40 BYN"))),
                new DemoDoctor("demo-doctor-neurologist", "demo-neurologist", "demo.neurologist@example.invalid",
                        "Демо-врач", "Невролог", "+10000000003", "Неврология", "DEMO-NEURO-001",
                        "Демонстрационное описание неврологических консультаций и оценки симптомов.",
                        "https://example.invalid/demo-neurologist.jpg", 12,
                        List.of(
                                new DoctorServiceInput("Первичная консультация невролога", "Демонстрационная услуга: оценка симптомов и рекомендации по обследованию.", "Демо: 50 BYN"),
                                new DoctorServiceInput("Повторная консультация невролога", "Демонстрационная услуга для проверки каталога услуг.", "Демо: 38 BYN"))));
    }

    private record DemoDoctor(
            String subject,
            String username,
            String email,
            String firstName,
            String lastName,
            String phone,
            String specialization,
            String license,
            String biography,
            String photoUrl,
            int experienceYears,
            List<DoctorServiceInput> services) { }
}
