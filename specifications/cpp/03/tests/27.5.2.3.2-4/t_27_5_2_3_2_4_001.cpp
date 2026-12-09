#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* e) { setp(b, e); }
    void bump(int n) { pbump(n); }
    char* nxt() const { return pptr(); }
};

int main() {
    char a[3] = {0, 0, 0};
    B b;
    b.setup(a, a + 3);
    b.bump(2);
    return (b.nxt() == a + 2) ? 0 : 1;
}
