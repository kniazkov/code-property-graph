#include <csignal>

volatile std::sig_atomic_t flag = 0;

int main() {
    flag = 1;
    return flag == 1 ? 0 : 1;
}
