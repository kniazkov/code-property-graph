struct E { int v; E() : v(7) {} };
int main() {
    int a = 0, b = 0;
    try { throw E(); } catch (E e) { a = e.v; }
    try { throw E(); } catch (E& e) { b = e.v; }
    return (a == 7 && b == 7) ? 0 : 1;
}
