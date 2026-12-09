#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* e) { setp(b, e); }
    char* nxt() const { return pptr(); }
};

int main() {
    char a[3] = {0, 0, 0};
    B b;
    b.setup(a, a + 3);
    return (b.nxt() == a) ? 0 : 1;
}
