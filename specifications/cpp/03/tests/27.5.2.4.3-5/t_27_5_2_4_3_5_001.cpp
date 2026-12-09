#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* n, char* e) { setg(b, n, e); }
};

int main() {
    char a[2] = {'a', 'b'};
    B b;
    b.setup(a, a, a + 2);
    char out[5];
    return (b.sgetn(out, 5) == 2) ? 0 : 1;
}
