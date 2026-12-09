int dtor = 0;
struct G { ~G() { ++dtor; } };
int main() {
    try { G g; throw 1; } catch (int) {}
    return (dtor == 1) ? 0 : 1;
}
