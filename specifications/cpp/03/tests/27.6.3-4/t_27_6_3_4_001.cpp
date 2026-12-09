#include <iomanip>
#include <sstream>

int main() {
    std::ostringstream os;
    os << std::setiosflags(std::ios_base::showpos) << 5;
    return (os.str() == "+5") ? 0 : 1;
}
