#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* n, char* e) { setg(b, n, e); }
    void bump(int n) { gbump(n); }
    char* nxt() const { return gptr(); }
};

int main() {
    char a[3] = {'a', 'b', 'c'};
    B b;
    b.setup(a, a, a + 3);
    b.bump(2);
    return (b.nxt() == a + 2) ? 0 : 1;
}
