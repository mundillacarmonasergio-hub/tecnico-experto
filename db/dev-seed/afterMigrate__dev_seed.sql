-- datos de prueba, solo dev. Se ejecuta después de cada migrate, por eso
-- todo lleva ON CONFLICT DO NOTHING.
-- no meto usuarios aquí a propósito, se crean desde la app

INSERT INTO machines (uid, name, model, manufacturer, location, install_date, last_maintenance) VALUES
 ('PRENSA-03',    'Prensa hidráulica 3', 'PH-200', 'Fabricante Demo', 'Nave 1', '2018-03-12', '2026-08-20'),
 ('TORNO-01',     'Torno CNC 1',         'TC-450', 'Fabricante Demo', 'Nave 2', '2020-06-01', '2026-09-05'),
 ('FRESADORA-02', 'Fresadora 2',         'FR-300', 'Fabricante Demo', 'Nave 2', '2019-11-23', '2026-07-14')
ON CONFLICT (uid) DO NOTHING;

INSERT INTO causes (name, category) VALUES
 ('Rodamiento desgastado',           'Mecánica'),
 ('Atasco de material',              'Mecánica'),
 ('Fallo del variador de frecuencia','Eléctrica'),
 ('Sobrecalentamiento del motor',    'Eléctrica'),
 ('Fuga en el circuito hidráulico',  'Hidráulica'),
 ('Filtro hidráulico obstruido',     'Hidráulica'),
 ('Sensor de posición defectuoso',   'Control'),
 ('Falta de lubricación',            'Mantenimiento')
ON CONFLICT (name) DO NOTHING;
