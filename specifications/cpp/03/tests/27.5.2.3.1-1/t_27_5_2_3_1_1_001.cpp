#include <streambuf>

struct B : std::streambuf {
    void setup(char* b, char* n, char* e) { setg(b, n, e); }
    char* beg() const { return eback(); }
};

int main() {
    char a[3] = {'a', 'b', 'c'};
    B b;
    b.setup(a, a, a + 3);
    return (b.beg() == a) ? 0 : 1;
}
