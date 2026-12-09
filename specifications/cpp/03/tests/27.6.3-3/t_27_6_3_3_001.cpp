#include <iomanip>
#include <sstream>

int main() {
    std::ostringstream os;
    os << std::showbase << std::resetiosflags(std::ios_base::showbase) << 1;
    return (os.str() == "1") ? 0 : 1;
}
