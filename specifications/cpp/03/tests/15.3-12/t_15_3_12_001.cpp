int destroyed = 0;
struct M { ~M() { ++destroyed; } };
struct C {
    M m;
    C() try { throw 1; } catch (...) { if (destroyed != 1) throw 99; }
};
int main() {
    try { C c; } catch (int) {}
    return (destroyed == 1) ? 0 : 1;
}
