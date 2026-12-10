int destroyed = 0;
struct E { E() {} E(const E&) {} ~E() { ++destroyed; } };
int main() {
    try { throw E(); }
    catch (E e) {}
    return (destroyed >= 1) ? 0 : 1;
}
