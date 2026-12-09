#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* e) { setp(b, e); }
};

int main() {
    char a[3] = {0, 0, 0};
    B b;
    b.setup(a, a + 3);
    char s[2] = {'x', 'y'};
    std::streamsize n = b.sputn(s, 2);
    return (n == 2 && a[0] == 'x' && a[1] == 'y') ? 0 : 1;
}
