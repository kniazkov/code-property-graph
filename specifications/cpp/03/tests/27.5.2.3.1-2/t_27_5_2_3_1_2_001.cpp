#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* n, char* e) { setg(b, n, e); }
    char* nxt() const { return gptr(); }
};

int main() {
    char a[3] = {'a', 'b', 'c'};
    B b;
    b.setup(a, a + 1, a + 3);
    return (b.nxt() == a + 1) ? 0 : 1;
}
