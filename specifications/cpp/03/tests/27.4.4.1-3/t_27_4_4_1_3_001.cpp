#include <ios>

struct MyIos : std::basic_ios<char> {
    MyIos() {}
    void setup(std::streambuf* sb) { init(sb); }
};

int main() {
    MyIos io;
    io.setup(0);
    bool ok = io.rdstate() == std::ios_base::badbit;
    ok = ok && io.tie() == 0;
    ok = ok && io.exceptions() == std::ios_base::goodbit;
    ok = ok && io.flags() == (std::ios_base::skipws | std::ios_base::dec);
    ok = ok && io.width() == 0;
    ok = ok && io.precision() == 6;
    return ok ? 0 : 1;
}
