package com.nxtime.nxtime.service.impl;

import com.nxtime.nxtime.config.CacheConfig;
import com.nxtime.nxtime.domain.AbsenceStatus;
import com.nxtime.nxtime.domain.Company;
import com.nxtime.nxtime.domain.OvertimeStatus;
import com.nxtime.nxtime.domain.Role;
import com.nxtime.nxtime.domain.RoleAuthorities;
import com.nxtime.nxtime.domain.TimeEntry;
import com.nxtime.nxtime.domain.User;
import com.nxtime.nxtime.domain.WorkStatus;
import com.nxtime.nxtime.dto.CompanyDashboardResponse;
import com.nxtime.nxtime.dto.EmployeeHoursDTO;
import com.nxtime.nxtime.dto.PersonalDashboardResponse;
import com.nxtime.nxtime.exception.ResourceNotFoundException;
import com.nxtime.nxtime.repository.AbsenceRequestRepository;
import com.nxtime.nxtime.repository.ComplaintRepository;
import com.nxtime.nxtime.repository.OvertimeAlertRepository;
import com.nxtime.nxtime.repository.TimeEntryRepository;
import com.nxtime.nxtime.repository.UserRepository;
import com.nxtime.nxtime.service.DashboardService;
import com.nxtime.nxtime.service.VacationBalanceService;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Optional;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Métricas agregadas del panel (Fase 10).
 *
 * Todas las sumas se hacen con GROUP BY en la base de datos (ver
 * {@link TimeEntryRepository}), no cargando entidades y sumando en
 * Java. Este servicio se limita a calcular los límites temporales y a
 * dar forma al resultado.
 *
 * "Hoy", "esta semana" y "este mes" se calculan en la zona horaria
 * ESPAÑOLA y luego se convierten a Instant, no en UTC: a las 00:30 de
 * un martes en Madrid, en UTC todavía es lunes, y el contador de "hoy"
 * mostraría las horas del día anterior. La semana empieza en lunes
 * (ISO-8601), no en domingo.
 *
 * Los resultados se cachean un minuto (ver {@link CacheConfig}): son
 * consultas sobre todo el histórico y nadie necesita el contador al
 * segundo. La clave incluye el día para que la caché no sobreviva al
 * cambio de fecha.
 */
@Service
@Transactional(readOnly = true)
public class DashboardServiceImpl implements DashboardService {

    private final TimeEntryRepository timeEntryRepository;
    private final AbsenceRequestRepository absenceRequestRepository;
    private final UserRepository userRepository;
    private final OvertimeAlertRepository overtimeAlertRepository;
    private final ComplaintRepository complaintRepository;
    private final VacationBalanceService vacationBalanceService;

    public DashboardServiceImpl(
            TimeEntryRepository timeEntryRepository,
            AbsenceRequestRepository absenceRequestRepository,
            UserRepository userRepository,
            OvertimeAlertRepository overtimeAlertRepository,
            ComplaintRepository complaintRepository,
            VacationBalanceService vacationBalanceService
    ) {
        this.timeEntryRepository = timeEntryRepository;
        this.absenceRequestRepository = absenceRequestRepository;
        this.userRepository = userRepository;
        this.overtimeAlertRepository = overtimeAlertRepository;
        this.complaintRepository = complaintRepository;
        this.vacationBalanceService = vacationBalanceService;
    }

    @Override
    @Cacheable(cacheNames = CacheConfig.DASHBOARD,
            key = "T(com.nxtime.nxtime.config.CacheConfig).clavePanelPersonal(#email)")
    public PersonalDashboardResponse getPersonalDashboard(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con email: " + email));

        ZoneId zona = user.zona();
        LocalDate hoy = LocalDate.now(zona);
        Instant inicioDeHoy = inicioDelDia(hoy, zona);
        Instant inicioDeSemana = inicioDelDia(hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), zona);
        Instant inicioDeMes = inicioDelDia(hoy.withDayOfMonth(1), zona);
        // Fin exclusivo: mañana a las 00:00. Cubre la jornada de hoy
        // entera sin depender de la hora a la que se consulte.
        Instant finExclusivo = inicioDelDia(hoy.plusDays(1), zona);

        long segundosHoy = timeEntryRepository.sumarSegundosTrabajados(user.getId(), inicioDeHoy, finExclusivo);
        long segundosSemana = timeEntryRepository.sumarSegundosTrabajados(user.getId(), inicioDeSemana, finExclusivo);
        long segundosMes = timeEntryRepository.sumarSegundosTrabajados(user.getId(), inicioDeMes, finExclusivo);

        long ausenciasPendientes =
                absenceRequestRepository.countByUsuarioAndEstado(user, AbsenceStatus.PENDIENTE);

        return new PersonalDashboardResponse(
                estadoActual(user),
                aMinutos(segundosHoy),
                aMinutos(segundosSemana),
                aMinutos(segundosMes),
                ausenciasPendientes,
                vacationBalanceService.getBalance(user, hoy.getYear()),
                aMinutosSemanales(user));
    }

    @Override
    @Cacheable(cacheNames = CacheConfig.DASHBOARD, key = "'empresa:' + #managerEmail + ':' + T(java.time.LocalDate).now(T(java.time.ZoneOffset).UTC)")
    public CompanyDashboardResponse getCompanyDashboard(String managerEmail) {
        User manager = userRepository.findByEmail(managerEmail)
                .orElseThrow(() -> new ResourceNotFoundException("Gestor no encontrado con email: " + managerEmail));

        Company empresa = manager.getEmpresa();
        ZoneId zona = empresa.zona();
        LocalDate hoy = LocalDate.now(zona);
        Instant inicioDeMes = inicioDelDia(hoy.withDayOfMonth(1), zona);
        Instant finExclusivo = inicioDelDia(hoy.plusDays(1), zona);

        long segundosMes =
                timeEntryRepository.sumarSegundosTrabajadosEmpresa(empresa.getId(), inicioDeMes, finExclusivo);

        List<EmployeeHoursDTO> horasPorEmpleado =
                timeEntryRepository.sumarSegundosPorEmpleado(empresa.getId(), inicioDeMes, finExclusivo).stream()
                        .map(fila -> new EmployeeHoursDTO(
                                fila.getUsuarioId(), fila.getNombre(), aMinutos(fila.getSegundos()),
                                !Boolean.FALSE.equals(fila.getActivo())))
                        .toList();

        // Un COUNT y no toda la plantilla en memoria para contarla (Fase A6).
        int empleadosActivos = (int) userRepository.countByEmpresaAndRolAndActivoTrue(empresa, Role.EMPLEADO);

        return new CompanyDashboardResponse(
                empleadosActivos,
                aMinutos(segundosMes),
                absenceRequestRepository.countByEmpresa_IdAndEstado(empresa.getId(), AbsenceStatus.PENDIENTE),
                timeEntryRepository.contarIncidenciasAbiertas(empresa),
                horasExtraPorRevisar(manager, hoy),
                denunciasAbiertas(manager),
                horasPorEmpleado);
    }

    /**
     * Las horas extra que quien mira el panel puede decidir: las abiertas de
     * este año, sin las suyas. Es la misma consulta que cuenta la bandeja
     * ({@code OvertimeServiceImpl.contarAbiertosDelEquipo}).
     *
     * Antes se contaban todas las abiertas de la empresa, de cualquier año y
     * también las propias, que nadie puede decidir sobre sí mismo (ADR 011):
     * el panel decía «3 sin revisar» y al entrar no había nada que revisar.
     */
    private long horasExtraPorRevisar(User manager, LocalDate hoy) {
        return overtimeAlertRepository.contarDeEmpresaEnRango(
                manager.getEmpresa().getId(),
                hoy.withDayOfYear(1),
                hoy.withDayOfYear(hoy.lengthOfYear()),
                manager.getId(),
                OvertimeStatus.ABIERTO);
    }

    /**
     * El contador del canal de denuncias, o null si quien mira el panel
     * no lo instruye (Fase G).
     *
     * Un GESTOR ve el resto del panel y no ve esta cifra, que es lo
     * coherente con que tampoco pueda leer ninguna denuncia: saber que
     * "hay 3 abiertas" el mismo día que despidió a alguien ya es
     * información sobre quién ha denunciado.
     *
     * Se devuelve null y no 0 justamente por eso: un cero afirma que no
     * hay ninguna, y afirmarlo sin permiso para saberlo es peor que
     * callar. La consulta no se hace siquiera.
     */
    private Long denunciasAbiertas(User manager) {
        if (!RoleAuthorities.de(manager).contains("denuncia:instruir")) {
            return null;
        }
        return complaintRepository.contarAbiertas(manager.getEmpresa().getId());
    }

    /**
     * El estado no se guarda en ninguna columna: se deriva de la jornada
     * abierta, si la hay (ver {@link WorkStatus}).
     */
    private WorkStatus estadoActual(User user) {
        Optional<TimeEntry> activa = timeEntryRepository.findByUsuarioAndHoraSalidaIsNull(user);
        if (activa.isEmpty()) {
            return WorkStatus.SIN_JORNADA;
        }
        return activa.get().isEnPausa() ? WorkStatus.EN_PAUSA : WorkStatus.TRABAJANDO;
    }

    private Instant inicioDelDia(LocalDate fecha, ZoneId zona) {
        return fecha.atStartOfDay(zona).toInstant();
    }

    /** Truncado, no redondeado: 89 segundos son 1 minuto trabajado, no 2. */
    private long aMinutos(long segundos) {
        return segundos / 60;
    }

    /**
     * La jornada esperada del usuario, de horas por semana a minutos.
     *
     * `horasSemanales` es un `BigDecimal` porque admite medias horas
     * (37,5 h es una jornada real y frecuente). Se multiplica en decimal
     * y se convierte al final, en vez de pasar por double: 37.5 * 60 en
     * coma flotante puede dar 2249.9999999999995.
     */
    private long aMinutosSemanales(User user) {
        BigDecimal horas = user.getHorasSemanales();
        if (horas == null) {
            return 0;
        }
        return horas.multiply(BigDecimal.valueOf(60)).longValue();
    }
}
