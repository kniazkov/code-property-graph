#include <sstream>

int main() {
    std::ostringstream os("abcdef");
    os.seekp(2, std::ios_base::beg);
    os << 'X';
    return (os.str() == "abXdef") ? 0 : 1;
}
