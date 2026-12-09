#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* e) { setp(b, e); }
};

int main() {
    char a[2] = {0, 0};
    B b;
    b.setup(a, a + 2);
    char s[5] = {'a', 'b', 'c', 'd', 'e'};
    return (b.sputn(s, 5) == 2) ? 0 : 1;
}
