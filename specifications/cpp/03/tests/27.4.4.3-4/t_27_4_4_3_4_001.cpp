#include <ios>

struct MyIos : std::basic_ios<char> {
    MyIos() {}
    void setup() { init(0); }
};

int main() {
    MyIos io;
    io.setup();
    io.clear(std::ios_base::failbit);
    return (io.rdstate() == (std::ios_base::failbit | std::ios_base::badbit)) ? 0 : 1;
}
