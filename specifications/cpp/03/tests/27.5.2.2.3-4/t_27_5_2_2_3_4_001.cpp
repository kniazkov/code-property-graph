#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* n, char* e) { setg(b, n, e); }
};

int main() {
    char a[3] = {'a', 'b', 'c'};
    B b;
    b.setup(a, a, a + 3);
    int c = b.sbumpc();
    return (c == 'a' && b.sgetc() == 'b') ? 0 : 1;
}
