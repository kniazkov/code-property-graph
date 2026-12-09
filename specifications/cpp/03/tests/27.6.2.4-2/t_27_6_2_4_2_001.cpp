#include <sstream>

int main() {
    std::ostringstream os("abcdef");
    os.seekp(std::streampos(2));
    os << 'X';
    return (os.str() == "abXdef") ? 0 : 1;
}
