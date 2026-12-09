#include <sstream>

int main() {
    std::ostringstream os;
    os << 42 << ' ' << 3.5;
    return (os.str() == "42 3.5") ? 0 : 1;
}
