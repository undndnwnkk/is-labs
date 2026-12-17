package ru.itmo.routes.service;

import jakarta.ejb.Stateless;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import ru.itmo.routes.cache.CacheStatisticsLogged;
import ru.itmo.routes.domain.Route;
import ru.itmo.routes.dto.RouteDto;
import ru.itmo.routes.dto.RouteForm;
import ru.itmo.routes.repository.LocationRepository;
import ru.itmo.routes.repository.RouteRepository;
import java.util.List;
import java.util.Optional;

@Stateless
@CacheStatisticsLogged
public class RouteService {
    @Inject private RouteRules rules;
    @Inject private RouteRepository repository;
    @Inject private LocationRepository locations;
    @Inject private Event<RouteChanged> changes;

    public List<RouteDto> page(String filter, String sort, boolean ascending, int page, int pageSize) {
        return RouteMapper.toRouteDtos(repository.findPage(filter, sort, ascending, Math.max(0, page) * pageSize, pageSize));
    }
    public long count(String filter) { return repository.count(filter); }
    public Optional<RouteDto> find(Integer id) {
        return id == null ? Optional.empty() : repository.findById(id).map(RouteMapper::toDto);
    }
    public List<RouteDto> all() { return RouteMapper.toRouteDtos(repository.findAll()); }

    public RouteDto create(RouteForm form) {
        rules.lock();
        rules.validate(form, null);
        Route route = new Route();
        RouteMapper.copy(form, route);
        bindLocations(route, form);
        Route saved = repository.save(route);
        changes.fire(new RouteChanged("created", saved.getId()));
        return RouteMapper.toDto(saved);
    }

    public RouteDto update(Integer id, RouteForm form) {
        rules.lock();
        Route stored = repository.findById(id).orElseThrow(() -> new BusinessException("Маршрут уже удалён"));
        rules.checkVersion(stored, form.getVersion());
        rules.validate(form, id);
        RouteMapper.copy(form, stored);
        bindLocations(stored, form);
        Route updated = repository.update(stored);
        changes.fire(new RouteChanged("updated", updated.getId()));
        return RouteMapper.toDto(updated);
    }

    public void delete(Integer id, Integer replacementId, Long version) {
        rules.lock();
        Route stored = repository.findById(id).orElseThrow(() -> new BusinessException("Маршрут уже удалён"));
        rules.checkVersion(stored, version);
        if (id != null && id.equals(replacementId)) throw new IllegalArgumentException("Замена должна отличаться от удаляемого маршрута");
        repository.deleteWithReplacement(id, replacementId);
        changes.fire(new RouteChanged("deleted", id));
    }

    public Integer deleteOneByRating(int rating) {
        rules.lock();
        Integer id = repository.deleteOneByRating(rating);
        if (id != null) changes.fire(new RouteChanged("deleted", id));
        return id;
    }
    public Optional<RouteDto> maxRating() { return repository.maxRating().map(RouteMapper::toDto); }
    public List<RouteDto> ratingLessThan(int rating) { return RouteMapper.toRouteDtos(repository.ratingLessThan(rating)); }
    public List<RouteDto> findBetween(Integer from, Integer to, String sort) {
        return RouteMapper.toRouteDtos(repository.findBetween(from, to, sort));
    }

    public Integer addBetween(String name, double cx, long cy, Integer from, Integer to, float distance, int rating) {
        rules.lock();
        RouteForm form = new RouteForm();
        form.setName(name);
        form.setCoordinateX(cx);
        form.setCoordinateY(cy);
        form.setFromId(from);
        form.setToId(to);
        form.setDistance(distance);
        form.setRating(rating);
        rules.validate(form, null);
        Integer id = repository.addBetween(name.trim(), cx, cy, from, to, distance, rating);
        changes.fire(new RouteChanged("created", id));
        return id;
    }

    private void bindLocations(Route route, RouteForm form) {
        if (form.getFromId() == null) throw new IllegalArgumentException("Выберите начальную локацию");
        route.setFrom(locations.reference(form.getFromId()));
        route.setTo(locations.reference(form.getToId()));
    }
}
