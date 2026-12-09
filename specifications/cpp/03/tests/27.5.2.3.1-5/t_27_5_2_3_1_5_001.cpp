#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* n, char* e) { setg(b, n, e); }
    char* beg() const { return eback(); }
    char* nxt() const { return gptr(); }
    char* endp() const { return egptr(); }
};

int main() {
    char a[3] = {'a', 'b', 'c'};
    B b;
    b.setup(a, a + 1, a + 3);
    return (b.beg() == a && b.nxt() == a + 1 && b.endp() == a + 3) ? 0 : 1;
}
