#include <sstream>

int main() {
    std::ostringstream os;
    os << "abc";
    return (os.tellp() == std::streampos(3)) ? 0 : 1;
}
