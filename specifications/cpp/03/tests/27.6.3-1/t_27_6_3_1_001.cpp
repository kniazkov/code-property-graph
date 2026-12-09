#include <iomanip>
#include <sstream>

int main() {
    std::ostringstream os;
    os << std::setw(3) << 1;
    return (os.str() == "  1") ? 0 : 1;
}
