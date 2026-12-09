#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* e) { setp(b, e); }
    char* beg() const { return pbase(); }
    char* nxt() const { return pptr(); }
    char* endp() const { return epptr(); }
};

int main() {
    char a[3] = {0, 0, 0};
    B b;
    b.setup(a, a + 3);
    return (b.beg() == a && b.nxt() == a && b.endp() == a + 3) ? 0 : 1;
}
