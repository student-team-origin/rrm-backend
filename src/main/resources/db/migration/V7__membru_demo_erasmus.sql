-- Andrei poate demonstra ambele niveluri de aprobare cu Elena și Ana.
INSERT INTO membru_grant (grant_id, utilizator_id, data_aderare)
SELECT grant_demo.id, student_demo.id, DATE '2026-09-15'
FROM grant_cercetare grant_demo
CROSS JOIN utilizator student_demo
WHERE grant_demo.cod = 'ERASMUS-DIGILAB'
  AND student_demo.email = 'andrei.popescu@student.usv.ro'
ON CONFLICT (grant_id, utilizator_id) DO NOTHING;
