#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* n, char* e) { setg(b, n, e); }
};

int main() {
    char a[4] = {'a', 'b', 'c', 'd'};
    B b;
    b.setup(a, a + 1, a + 4);
    return (b.in_avail() == 3) ? 0 : 1;
}
