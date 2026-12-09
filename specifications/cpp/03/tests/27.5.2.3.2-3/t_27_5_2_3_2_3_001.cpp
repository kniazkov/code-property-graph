#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* e) { setp(b, e); }
    char* endp() const { return epptr(); }
};

int main() {
    char a[3] = {0, 0, 0};
    B b;
    b.setup(a, a + 3);
    return (b.endp() == a + 3) ? 0 : 1;
}
