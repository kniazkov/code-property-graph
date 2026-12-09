#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* n, char* e) { setg(b, n, e); }
};

int main() {
    char a[3] = {'a', 'b', 'c'};
    B b;
    b.setup(a, a, a + 3);
    char out[2] = {0, 0};
    std::streamsize n = b.sgetn(out, 2);
    return (n == 2 && out[0] == 'a' && out[1] == 'b') ? 0 : 1;
}
