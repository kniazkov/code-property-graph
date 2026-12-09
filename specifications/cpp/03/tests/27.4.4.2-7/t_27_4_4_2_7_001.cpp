#include <sstream>

struct MyIos : std::basic_ios<char> {
    MyIos(std::streambuf* sb) : std::basic_ios<char>(sb) {}
};

int main() {
    std::stringbuf a;
    std::stringbuf b;
    MyIos io(&a);
    std::streambuf* old = io.rdbuf();
    std::streambuf* ret = io.rdbuf(&b);
    return (ret == old) ? 0 : 1;
}
