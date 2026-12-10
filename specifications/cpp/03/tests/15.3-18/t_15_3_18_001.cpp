struct E { E() {} E(const E&) {} ~E() {} };
int main() {
    bool ok = false;
    try { throw E(); }
    catch (E e) { ok = true; }
    return ok ? 0 : 1;
}
