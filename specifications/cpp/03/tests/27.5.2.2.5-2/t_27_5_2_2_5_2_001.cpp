#include <streambuf>

struct B : std::streambuf {
    int calls;
    B() : calls(0) {}
protected:
    std::streamsize xsputn(const char*, std::streamsize n) { ++calls; return n; }
};

int main() {
    B b;
    char s[2] = {'a', 'b'};
    std::streamsize n = b.sputn(s, 2);
    return (n == 2 && b.calls == 1) ? 0 : 1;
}
