CREATE TABLE team (id INTEGER, parent_id INTEGER);
INSERT INTO team VALUES (4, NULL), (5, 4), (6, 5), (7, 6), (20, NULL);

CREATE TABLE task (id INTEGER, team_id INTEGER, title TEXT, archived INTEGER, priority INTEGER);
INSERT INTO task VALUES
    (101, 4, 'night shift dispatch', 0, 3),
    (102, 5, 'day shift', 0, 2),
    (103, 6, 'night shift review', 0, 1),
    (104, 6, 'night shift archive', 1, 3),
    (105, 5, 'day shift follow-up', 0, 3),
    (106, 6, 'night shift opening', 0, 3),
    (107, 5, 'overnight', 0, 1),
    (108, 7, 'night shift too deep', 0, 3),
    (109, 20, 'night shift outside tree', 0, 3);

CREATE TABLE task_event (id INTEGER, task_id INTEGER, status TEXT, created_at INTEGER);
INSERT INTO task_event VALUES
    (1, 101, 'CLOSED', 5), (2, 101, 'OPEN', 5),
    (3, 102, 'OPEN', 4), (4, 102, 'PENDING', 6), (5, 104, 'OPEN', 4),
    (6, 105, 'CLOSED', 4), (7, 106, 'OPEN', 4), (8, 107, 'PENDING', 4),
    (9, 108, 'OPEN', 4), (10, 109, 'OPEN', 4);

CREATE TABLE task_note (task_id INTEGER, body TEXT);
INSERT INTO task_note VALUES (102, 'Cover night shift'), (102, 'Pair on night shift'), (107, 'day shift');
