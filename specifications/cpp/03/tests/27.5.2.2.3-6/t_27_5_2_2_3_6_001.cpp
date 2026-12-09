#include <streambuf>

struct B : std::streambuf {
    int calls;
    B() : calls(0) {}
protected:
    std::streamsize xsgetn(char*, std::streamsize n) { ++calls; return n; }
};

int main() {
    B b;
    char buf[2];
    std::streamsize n = b.sgetn(buf, 2);
    return (n == 2 && b.calls == 1) ? 0 : 1;
}
