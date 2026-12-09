#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* n, char* e) { setg(b, n, e); }
    char* endp() const { return egptr(); }
};

int main() {
    char a[3] = {'a', 'b', 'c'};
    B b;
    b.setup(a, a, a + 3);
    return (b.endp() == a + 3) ? 0 : 1;
}
