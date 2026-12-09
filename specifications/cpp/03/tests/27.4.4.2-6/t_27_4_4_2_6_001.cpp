#include <sstream>

struct MyIos : std::basic_ios<char> {
    MyIos(std::streambuf* sb) : std::basic_ios<char>(sb) {}
};

int main() {
    std::stringbuf a;
    std::stringbuf b;
    MyIos io(&a);
    io.setstate(std::ios_base::failbit);
    io.rdbuf(&b);
    return (io.rdstate() == std::ios_base::goodbit) ? 0 : 1;
}
