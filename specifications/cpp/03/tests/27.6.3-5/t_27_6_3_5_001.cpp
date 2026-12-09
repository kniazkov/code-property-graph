#include <iomanip>
#include <sstream>

int main() {
    std::ostringstream os;
    os << std::setbase(8) << 8;
    return (os.str() == "10") ? 0 : 1;
}
