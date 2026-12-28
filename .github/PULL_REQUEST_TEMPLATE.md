## Summary

- What changed and why?

## Checklist

- [ ] Backend tests pass (`pytest && python devdb.py check-migrations`) if backend changed
- [ ] Web checks pass (`pnpm lint && pnpm test && pnpm build`) if web changed
- [ ] Android checks pass (`./gradlew check` in `frontends/android`) if the app changed
- [ ] No ads, trackers, or personal secrets introduced
