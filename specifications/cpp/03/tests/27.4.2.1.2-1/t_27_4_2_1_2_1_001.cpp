#include <iomanip>
#include <sstream>

int main() {
    std::ostringstream os;
    os.setf(std::ios_base::hex, std::ios_base::basefield);
    os << 255;
    return (os.str() == "ff") ? 0 : 1;
}
