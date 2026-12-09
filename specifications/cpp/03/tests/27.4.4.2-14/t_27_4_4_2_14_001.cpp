#include <sstream>

int main() {
    std::ostringstream os;
    char old = os.fill();
    char ret = os.fill('*');
    return (ret == old) ? 0 : 1;
}
