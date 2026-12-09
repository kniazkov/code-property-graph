#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* e) { setp(b, e); }
};

int main() {
    char a[3] = {0, 0, 0};
    B b;
    b.setup(a, a + 3);
    int c = b.sputc('x');
    return (c == 'x' && a[0] == 'x') ? 0 : 1;
}
