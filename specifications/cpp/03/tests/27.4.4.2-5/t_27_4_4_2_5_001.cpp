#include <sstream>

struct MyIos : std::basic_ios<char> {
    MyIos(std::streambuf* sb) : std::basic_ios<char>(sb) {}
};

int main() {
    std::stringbuf a;
    std::stringbuf b;
    MyIos io(&a);
    io.rdbuf(&b);
    return (io.rdbuf() == &b) ? 0 : 1;
}
