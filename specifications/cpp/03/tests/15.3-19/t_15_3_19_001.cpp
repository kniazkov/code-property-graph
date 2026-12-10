struct E { int v; E() : v(1) {} };
int main() {
    int seen = 0;
    try {
        try { throw E(); }
        catch (E& e) { e.v = 5; throw; }
    } catch (E& e) { seen = e.v; }
    return (seen == 5) ? 0 : 1;
}
