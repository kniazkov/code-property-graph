#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* n, char* e) { setg(b, n, e); }
};

int main() {
    char a[3] = {'a', 'b', 'c'};
    B b;
    b.setup(a, a + 1, a + 3);
    int c = b.sputbackc('a');
    return (c == 'a' && b.sgetc() == 'a') ? 0 : 1;
}
