#include <iomanip>
#include <sstream>

int main() {
    std::ostringstream os;
    os << std::setprecision(3) << 3.14159;
    return (os.str() == "3.14") ? 0 : 1;
}
