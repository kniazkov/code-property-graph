#include <streambuf>

struct B : std::streambuf {
    int calls;
    B() : calls(0) {}
protected:
    std::streambuf* setbuf(char*, std::streamsize) { ++calls; return this; }
};

int main() {
    B b;
    b.pubsetbuf(0, 0);
    return (b.calls == 1) ? 0 : 1;
}
