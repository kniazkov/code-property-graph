#include <iomanip>
#include <sstream>

int main() {
    std::ostringstream os;
    os << std::setbase(16) << 255;
    return (os.str() == "ff") ? 0 : 1;
}
