#include <iomanip>
#include <sstream>

int main() {
    std::ostringstream os;
    os << std::setfill('*') << std::setw(3) << 7;
    return (os.str() == "**7") ? 0 : 1;
}
