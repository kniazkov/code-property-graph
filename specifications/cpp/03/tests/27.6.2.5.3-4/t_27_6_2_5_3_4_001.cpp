#include <sstream>

int main() {
    std::ostringstream os;
    os << std::hex;
    os << 255;
    return (os.str() == "ff") ? 0 : 1;
}
